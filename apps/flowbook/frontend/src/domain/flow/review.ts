import type { Kit } from '../kit/kit';
import { partOf } from '../kit/kit';
import type { Body, Exemption, Finding, Flow, FlowElement, FlowNode } from './flow';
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

/** 이미지만 보이는 요소의 수. 이미지 역할의 부품, 글자 없이 이미지만 받은 부품, 직접 넣은 이미지 조각을 센다. */
export function imageCount(body: Body, kit: Kit | undefined): number {
  return shownElements(body).reduce((sum, element) => sum + imagesIn(element, kit), 0);
}

function imagesIn(element: FlowElement, kit: Kit | undefined): number {
  if (element.type === 'exception') return element.pieces.filter((piece) => piece.kind === 'IMAGE').length;
  const values = Object.entries(element.inputs);
  if (!values.some(([, value]) => typeof value === 'object')) return 0;
  const part = partOf(kit, element.part);
  if (part?.role === 'MEDIA') return 1;
  const texts = new Set(part?.inputs.filter((input) => input.type === 'TEXT').map((input) => input.name));
  return values.some(([name, value]) => texts.has(name) && typeof value === 'string' && value.trim() !== '')
    ? 0
    : 1;
}

/** 보이는 것의 절반 이상이 이미지다. 그림 한 장으로 화면을 대신하면 예외 비율로는 드러나지 않는다. */
export function mostlyImages(body: Body, kit: Kit | undefined): boolean {
  const images = imageCount(body, kit);
  return images > 0 && images * 2 >= body.parts + body.pieces;
}

export interface PointsToReview {
  readonly images: readonly { readonly node: FlowNode; readonly images: number; readonly total: number }[];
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
      .filter(
        ({ body, inherited }) => mostlyImages(body, kit) && !(inherited && mostlyImages(inherited, kit)),
      )
      .map(({ node, body }) => ({ node, images: imageCount(body, kit), total: body.parts + body.pieces })),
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
