import { useId, useMemo, useState } from 'react';
import type { Comparison } from '../../../../../application/document/documentUseCases';
import type { Block } from '../../../../../domain/document/block';
import { buildDiffRows, DIFF_MARKER, type DiffRow } from '../../../../../domain/document/diffView';
import {
  blockSource,
  describeBlock,
  type HistoryBlock,
  type HistoryChange,
} from '../../../../../domain/flow/blockHistory';
import { historyNames } from '../../../../../domain/flow/historyNames';

const FOLD_LENGTH = 200;
const FOLD_LINES = 5;
/** One block can hold thousands of changes; drawing them in steps keeps the page responsive. */
const FIRST_CHANGES = 30;
const MORE_CHANGES = 100;

function folded(text: string): string {
  return text.split('\n', FOLD_LINES).join('\n').slice(0, FOLD_LENGTH);
}

function FoldedText({ text }: { text: string }) {
  const [open, setOpen] = useState(false);
  const short = folded(text);
  if (short === text) return <span className="history-text">{text}</span>;
  return (
    <>
      <span className="history-text">{open ? text : `${short}…`}</span>
      <button
        type="button"
        className="btn btn-ghost btn-small"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        {open ? '접기' : '펼치기'}
      </button>
    </>
  );
}

function BlockSource({ label, block }: { label: string; block: Block }) {
  const [open, setOpen] = useState(false);
  return (
    <div className="history-source">
      <button
        type="button"
        className="btn btn-ghost btn-small"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        {label} {open ? '닫기' : '보기'}
      </button>
      {open ? <pre>{blockSource(block)}</pre> : null}
    </div>
  );
}

function grouped(changes: readonly HistoryChange[]): { layer: string; changes: HistoryChange[] }[] {
  const groups: { layer: string; changes: HistoryChange[] }[] = [];
  for (const change of changes) {
    const last = groups.at(-1);
    if (last?.layer === change.layer) last.changes.push(change);
    else groups.push({ layer: change.layer, changes: [change] });
  }
  return groups;
}

function BlockChanges({ changes, afterLabel }: { changes: readonly HistoryChange[]; afterLabel: string }) {
  const [shown, setShown] = useState(FIRST_CHANGES);
  const hidden = changes.length - shown;
  return (
    <>
      {grouped(changes.slice(0, shown)).map((group, index) => (
        <section key={index} className="history-layer">
          {group.layer === '' ? null : <h3>{group.layer}</h3>}
          {group.changes.map((change, at) => (
            <dl key={at} className="history-change">
              <dt>{change.field}</dt>
              <dd className="history-change-before">
                <span className="history-side">이전</span>
                <FoldedText text={change.before} />
              </dd>
              <dd className="history-change-after">
                <span className="history-side">{afterLabel}</span>
                <FoldedText text={change.after} />
              </dd>
            </dl>
          ))}
        </section>
      ))}
      {hidden > 0 ? (
        <button type="button" className="btn btn-small" onClick={() => setShown(shown + MORE_CHANGES)}>
          변경 {hidden}개 더 보기
        </button>
      ) : null}
    </>
  );
}

function HistoryRow({
  row,
  detail,
  afterLabel,
  onRestore,
}: {
  row: DiffRow;
  detail: HistoryBlock;
  afterLabel: string;
  onRestore?: () => void;
}) {
  const titleId = useId();
  const words = [detail.kind, detail.code, detail.name].filter((word) => word !== '');
  return (
    <article className={`history-row history-row-${row.marker ?? 'same'}`} aria-labelledby={titleId}>
      <span className="history-marker" aria-label={row.marker ?? undefined}>
        {row.marker === null ? '' : DIFF_MARKER[row.marker]}
      </span>
      <div className="history-row-body">
        <div className="history-block-head">
          <h2 id={titleId} className="history-block-title">
            <span className="history-block-kind">{words[0]}</span>
            {words.length > 1 ? ` ${words.slice(1).join(' ')}` : null}
          </h2>
          {onRestore === undefined ? null : (
            <button type="button" className="btn btn-small" onClick={onRestore}>
              이 블록만 복원
            </button>
          )}
        </div>
        {detail.facts.length === 0 ? null : (
          <dl className="history-facts">
            {detail.facts.map((fact) => (
              <div key={fact.label}>
                <dt>{fact.label}</dt>
                <dd>
                  <FoldedText text={fact.value} />
                </dd>
              </div>
            ))}
          </dl>
        )}
        <BlockChanges changes={detail.changes} afterLabel={afterLabel} />
        {row.marker === 'modified' && detail.changes.length === 0 ? (
          <p className="muted small">항목으로 풀어 보여 줄 수 없는 변경입니다. 원문을 비교하세요.</p>
        ) : null}
        {detail.sources.map((source) => (
          <BlockSource key={source.label} {...source} />
        ))}
      </div>
    </article>
  );
}

/** The block view of a comparison: every block by name, and inside a changed one only what differs. */
export function HistoryBlocks({
  comparison,
  onlyChanged,
  initialRevision,
  againstCurrent,
  onRestore,
}: {
  comparison: Comparison;
  onlyChanged: boolean;
  initialRevision: boolean;
  /** Whether the later side is the document as it is now rather than another revision. */
  againstCurrent: boolean;
  onRestore?: (blockId: string) => void;
}) {
  const rows = useMemo(() => {
    const was = historyNames(comparison.fromBlocks);
    const now = historyNames(comparison.toBlocks);
    const earlier = new Set(comparison.fromBlocks.map((block) => block.id));
    return buildDiffRows(comparison.fromBlocks, comparison.toBlocks, comparison.diff).map((row) => ({
      row,
      detail: describeBlock(row, was, now),
      restorable: (row.marker === 'modified' || row.marker === 'removed') && earlier.has(row.block.id),
    }));
  }, [comparison]);
  const visible = onlyChanged ? rows.filter(({ row }) => row.marker !== null) : rows;
  if (visible.length === 0)
    return (
      <p className="muted">
        {initialRevision ? '첫 리비전에 본문이 없습니다.' : '두 버전의 본문이 같습니다.'}
      </p>
    );
  return (
    <div className="history-diff">
      {visible.map(({ row, detail, restorable }) => (
        <HistoryRow
          key={`${row.block.id}:${row.marker ?? 'same'}`}
          row={row}
          detail={detail}
          afterLabel={againstCurrent ? '지금' : '이후'}
          onRestore={onRestore !== undefined && restorable ? () => onRestore(row.block.id) : undefined}
        />
      ))}
    </div>
  );
}
