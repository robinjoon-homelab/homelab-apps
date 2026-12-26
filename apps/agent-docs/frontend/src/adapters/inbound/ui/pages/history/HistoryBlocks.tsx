import { useEffect, useId, useMemo, useRef, useState } from 'react';
import type { Comparison } from '../../../../../application/document/documentUseCases';
import type { Block } from '../../../../../domain/document/block';
import { buildDiffRows, DIFF_MARKER, type DiffRow } from '../../../../../domain/document/diffView';
import { foldedText } from '../../../../../domain/flow/foldedText';
import {
  blockSource,
  describeBlock,
  type HistoryBlock,
  type HistoryChange,
} from '../../../../../domain/flow/blockHistory';
import { historyNames } from '../../../../../domain/flow/historyNames';

/** One block can hold thousands of changes; drawing them in steps keeps the page responsive. */
const FIRST_CHANGES = 30;
const MORE_CHANGES = 100;

function FoldedText({ text, other }: { text: string; other?: string }) {
  const [open, setOpen] = useState(false);
  const short = foldedText(text, other);
  if (short === text) return <span className="history-text">{text}</span>;
  return (
    <>
      <span className="history-text">{open ? text : short}</span>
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

type ChangeGroup = { readonly layer: string; readonly first: number; readonly changes: HistoryChange[] };

function grouped(changes: readonly HistoryChange[]): ChangeGroup[] {
  const groups: ChangeGroup[] = [];
  changes.forEach((change, index) => {
    const last = groups.at(-1);
    if (last?.layer === change.layer) last.changes.push(change);
    else groups.push({ layer: change.layer, first: index, changes: [change] });
  });
  return groups;
}

function BlockChanges({ changes, afterLabel }: { changes: readonly HistoryChange[]; afterLabel: string }) {
  const [shown, setShown] = useState(FIRST_CHANGES);
  const [resumeAt, setResumeAt] = useState<number | null>(null);
  const resume = useRef<HTMLDListElement>(null);
  const hidden = changes.length - shown;
  // The last press removes the button that has the focus, so the reader goes on from what it revealed.
  useEffect(() => {
    if (resumeAt !== null) resume.current?.focus();
  }, [resumeAt]);
  const showMore = () => {
    if (hidden <= MORE_CHANGES) setResumeAt(shown);
    setShown(shown + MORE_CHANGES);
  };
  return (
    <>
      {grouped(changes.slice(0, shown)).map((group) => (
        <section key={group.first} className="history-layer">
          {group.layer === '' ? null : <h3>{group.layer}</h3>}
          {group.changes.map((change, offset) => {
            const resumes = group.first + offset === resumeAt;
            return (
              <dl
                key={offset}
                ref={resumes ? resume : undefined}
                tabIndex={resumes ? -1 : undefined}
                className="history-change"
              >
                <dt>{change.field}</dt>
                <dd className="history-change-before">
                  <span className="history-side">이전</span>
                  <FoldedText text={change.before} other={change.after} />
                </dd>
                <dd className="history-change-after">
                  <span className="history-side">{afterLabel}</span>
                  <FoldedText text={change.after} other={change.before} />
                </dd>
              </dl>
            );
          })}
        </section>
      ))}
      {hidden > 0 ? (
        <button type="button" className="btn btn-small" onClick={showMore}>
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
          <p className="muted small">항목별로 보여 줄 차이가 없습니다. 저장된 원문을 비교하세요.</p>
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
