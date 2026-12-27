import type { Kit } from '../kit/kit';
import { filledInputs, partOf } from '../kit/kit';
import type { Body, Exemption, Finding, Flow, FlowNode } from './flow';
import { drawable, screenOf, shownElements } from './flow';

/* 규칙만으로 막지 못해 사람이 판단할 것을 흐름 전체에서 모은다. */

export type FindingKind = 'GAP' | 'VIOLATION' | 'REMAINING' | 'WARNING';

export interface NotedFinding extends Finding {
  readonly kind: FindingKind;
}

/** 서버가 준 지적을 종류와 함께 급한 순서로 잇는다. */
export function notedFindings(flow: Flow): readonly NotedFinding[] {
  const noted = (kind: FindingKind, findings: readonly Finding[]) =>
    findings.map((finding) => ({ ...finding, kind }));
  return [
    ...noted('GAP', flow.gaps),
    ...noted('VIOLATION', flow.violations),
    ...noted('REMAINING', flow.remaining),
    ...noted('WARNING', flow.warnings),
  ];
}

/** 이미지가 들어간 요소마다 하나, 직접 넣은 이미지 조각마다 하나. 사람이 이 수를 보고 판단하므로 빠뜨리지 않는다. */
export function imagesIn(body: Body, kit: Kit | undefined): readonly string[] {
  return shownElements(body).flatMap((element) => {
    if (element.type === 'exception') {
      return element.pieces
        .filter((piece) => piece.kind === 'IMAGE')
        .map((piece, index) => `${element.el} ${index} ${piece.content}`);
    }
    const part = partOf(kit, element.part);
    // 요소에 적지 않은 이미지도 기본값으로 그려진다.
    const values =
      part === undefined ? Object.values(element.inputs) : [...filledInputs(part, element.inputs).values()];
    const assets = values.flatMap((value) => (typeof value === 'object' ? [value.asset] : []));
    return assets.length === 0 ? [] : [`${element.el} ${assets.join(' ')}`];
  });
}

interface ScreenWithImages {
  readonly node: FlowNode;
  readonly images: number;
  /** 규칙이 센 부품과 조각의 수. */
  readonly total: number;
}

/** 규칙은 배치 부품을 세지 않아 이미지가 있어도 전체가 0일 수 있다. */
function shareOf({ images, total }: ScreenWithImages): number {
  return images / Math.max(1, total);
}

export interface PointsToReview {
  /** 이미지가 있는 화면을 비율이 높은 것부터. 그림 한 장으로 화면을 대신해도 예외 비율로는 드러나지 않는다. */
  readonly images: readonly ScreenWithImages[];
  readonly exceptions: readonly { readonly node: FlowNode; readonly exception: Exemption }[];
  readonly skips: readonly { readonly node: FlowNode; readonly rule: string; readonly reason: string }[];
}

/** 상태가 주인 화면에서 물려받은 것은 화면에서 한 번만 알린다. */
export function pointsToReview(flow: Flow, kit: Kit | undefined): PointsToReview {
  const drawn = flow.nodes.filter(drawable).flatMap((node) => {
    const body = flow.bodies.get(node.id);
    const owner = node.kind === 'STATE' ? screenOf(flow, node) : undefined;
    return body === undefined ? [] : [{ node, body, inherited: flow.bodies.get(owner?.id ?? '') }];
  });
  return {
    images: drawn
      .flatMap(({ node, body, inherited }) => {
        const images = imagesIn(body, kit);
        const known = inherited === undefined ? [] : imagesIn(inherited, kit);
        return images.every((image) => known.includes(image))
          ? []
          : [{ node, images: images.length, total: body.parts + body.pieces }];
      })
      .toSorted((a, b) => shareOf(b) - shareOf(a)),
    exceptions: drawn.flatMap(({ node, body, inherited }) => {
      const known = new Set(inherited === undefined ? [] : exceptionsIn(inherited).map(signature));
      return exceptionsIn(body)
        .filter((exception) => !known.has(signature(exception)))
        .map((exception) => ({ node, exception }));
    }),
    skips: flow.nodes.flatMap((node) => node.skips.map((skip) => ({ node, ...skip }))),
  };
}

export function exceptionsIn(body: Body): readonly Exemption[] {
  return shownElements(body).filter((element) => element.type === 'exception');
}

function signature({ el, reason, tried, pieces }: Exemption): string {
  return JSON.stringify([el, reason, tried, pieces]);
}
