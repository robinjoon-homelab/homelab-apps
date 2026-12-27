import type { FindingKind, NotedFinding } from '../../../../domain/flow/review';
import { findingKinds } from '../../../../domain/flow/words';
import type { IconName } from '../common/Icon';
import { Icon } from '../common/Icon';

/** 종류를 색과 함께 아이콘과 글자로도 구별한다. */
export const findingIcons: Readonly<Record<FindingKind, IconName>> = {
  GAP: 'warning',
  VIOLATION: 'stop',
  REMAINING: 'todo',
  WARNING: 'info',
};

export function FindingBadge({ kind }: { readonly kind: FindingKind }) {
  return (
    <span className="finding-kind" data-finding={kind}>
      <Icon name={findingIcons[kind]} size={13} />
      {findingKinds[kind]}
    </span>
  );
}

/** `빈틈 2, 참고 1`처럼 종류마다 센 말. */
export function countByKind(findings: readonly NotedFinding[]): string {
  return (Object.keys(findingKinds) as FindingKind[])
    .map((kind) => ({ kind, count: findings.filter((finding) => finding.kind === kind).length }))
    .filter(({ count }) => count > 0)
    .map(({ kind, count }) => `${findingKinds[kind]} ${count}`)
    .join(', ');
}
