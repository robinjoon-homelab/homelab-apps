import { useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { NEW_DOCUMENT_ERROR_TEXT } from '../../../../application/document/documentUseCases';
import { isNotVisible } from '../../../../application/shared/ports/errors';
import { useServices } from '../../../../config/ServicesContext';
import type { FlowFrame } from '../../../../domain/document/block';
import { documentHref, normalizePath } from '../../../../domain/document/document';
import { FRAMES } from '../../../../domain/flow/flow';
import { newDesignFlow } from '../../../../domain/flow/newDesignFlow';
import { randomBlockId } from '../common/blockId';
import { Dialog } from '../common/Dialog';
import { errorMessage } from '../common/States';
import { defaultDesignTheme, designEditingCatalog } from '../pages/document/design/designSystemCatalog';
import { useShell } from './ShellContext';
import './newDocument.css';

const initialTheme = designEditingCatalog(defaultDesignTheme);

type FlowDraft = { path: string; title: string; frame: FlowFrame; idPrefix: string };

function DocumentFields({ draft, onChange }: { draft: FlowDraft; onChange: (next: FlowDraft) => void }) {
  return (
    <>
      <div className="field">
        <label htmlFor="new-document-title">제목</label>
        <input
          id="new-document-title"
          className="input"
          value={draft.title}
          onChange={(event) => onChange({ ...draft, title: event.target.value })}
        />
      </div>
      <div className="field">
        <label htmlFor="new-document-path">경로</label>
        <input
          id="new-document-path"
          className="input mono"
          value={draft.path}
          placeholder="guides/setup"
          onChange={(event) => onChange({ ...draft, path: event.target.value })}
        />
        <span className="field-hint">
          슬래시 앞부분은 상위 경로입니다. 예: guides/setup은 guides 아래에 놓입니다. 상위 경로에 문서가
          없어도 됩니다.
        </span>
      </div>
      <div className="new-flow-settings">
        <label>
          문서 기본 틀
          <select
            value={draft.frame}
            onChange={(event) => onChange({ ...draft, frame: event.target.value as FlowFrame })}
          >
            {Object.entries(FRAMES).map(([key, value]) => (
              <option key={key} value={key}>
                {value[0]} {value[1]}×{value[2]}
              </option>
            ))}
          </select>
        </label>
        <label>
          화면 ID 접두어
          <input
            value={draft.idPrefix}
            maxLength={4}
            onChange={(event) =>
              onChange({ ...draft, idPrefix: event.target.value.toUpperCase().replace(/[^A-Z0-9]/g, '') })
            }
          />
        </label>
        <span>
          기본 테마 {initialTheme.label} {initialTheme.version}으로 편집을 시작합니다. 빈 화면{' '}
          {draft.idPrefix || 'S'}-01 하나가 들어 있습니다.
        </span>
      </div>
    </>
  );
}

export function NewDocumentDialog({
  spaceSlug,
  initialPath,
  onClose,
  onCreated,
}: {
  spaceSlug: string;
  initialPath: string;
  onClose: () => void;
  onCreated: () => void;
}) {
  const services = useServices();
  const { spaces } = useShell();
  const navigate = useNavigate();
  const spaceName = spaces?.find((space) => space.slug === spaceSlug)?.name ?? spaceSlug;
  const [flow, setFlow] = useState<FlowDraft>({
    path: initialPath,
    title: '',
    frame: 'phone',
    idPrefix: 'M',
  });
  const [errors, setErrors] = useState<readonly string[]>([]);
  const [busy, setBusy] = useState(false);
  const operation = useRef<{
    payload: string;
    opId: string;
    blocks: ReturnType<typeof newDesignFlow>;
  } | null>(null);
  const parentPath = normalizePath(initialPath);

  const submit = async (): Promise<void> => {
    if (busy) return;
    const payload = JSON.stringify(flow);
    if (operation.current?.payload !== payload) {
      operation.current = {
        payload,
        opId: crypto.randomUUID(),
        blocks: newDesignFlow(randomBlockId(), randomBlockId(), flow.frame, flow.idPrefix, initialTheme),
      };
    }
    setBusy(true);
    setErrors([]);
    try {
      const result = await services.documents.create(spaceSlug, flow.path, flow.title, {
        frame: flow.frame,
        idPrefix: flow.idPrefix,
        opId: operation.current.opId,
        blocks: operation.current.blocks,
      });
      if (!result.ok) {
        setErrors(result.error.map((error) => NEW_DOCUMENT_ERROR_TEXT[error]));
        return;
      }
      onCreated();
      onClose();
      // A new document opens for editing; existing ones open for reading.
      void navigate(documentHref(result.value.space.slug, result.value.id), { state: { flowEdit: true } });
    } catch (error) {
      setErrors([isNotVisible(error) ? '여기에 문서를 만들 수 없습니다.' : errorMessage(error)]);
    } finally {
      setBusy(false);
    }
  };

  const close = () => {
    if (!busy) onClose();
  };
  return (
    <Dialog
      dismissOnBackdrop
      open
      title="새 문서"
      onClose={close}
      footer={
        <>
          <button type="button" className="btn" disabled={busy} onClick={close}>
            취소
          </button>
          <button type="submit" form="new-document" className="btn btn-primary" disabled={busy}>
            {busy ? '만드는 중…' : '문서 만들기'}
          </button>
        </>
      }
    >
      <form
        id="new-document"
        onKeyDown={(event) => {
          if (event.key === 'Enter' && event.nativeEvent.isComposing) event.preventDefault();
        }}
        onSubmit={(event) => {
          event.preventDefault();
          void submit();
        }}
      >
        <p className="muted new-document-context">
          새 문서가 만들어질 스페이스 · {spaceName}
          {parentPath === '' ? '' : ` / ${parentPath}`}
        </p>
        <fieldset className="new-document-fields" disabled={busy}>
          <DocumentFields draft={flow} onChange={setFlow} />
        </fieldset>
        {errors.map((error) => (
          <p key={error} className="field-error" role="alert">
            {error}
          </p>
        ))}
      </form>
    </Dialog>
  );
}
