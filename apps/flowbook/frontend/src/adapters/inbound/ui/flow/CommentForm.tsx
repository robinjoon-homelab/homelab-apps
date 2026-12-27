import type { KeyboardEvent, ReactNode } from 'react';
import { useId, useState } from 'react';
import type { ApiErrorKind } from '../../../../application/apiError';
import { errorKind } from '../../../../application/apiError';
import { failureText } from '../common/parts';
import { useSession } from '../common/session';

/** 보내지 못하면 적은 글을 그대로 두고 이유를 보여 준다. */
export function CommentForm({
  draftKey,
  label,
  submit,
  initial = '',
  onSubmit,
  onCancel,
  children,
}: {
  /** 다 쓰지 않은 글을 다시 찾을 이름. */
  readonly draftKey: string;
  readonly label: string;
  readonly submit: string;
  readonly initial?: string;
  readonly onSubmit: (body: string) => Promise<void>;
  readonly onCancel?: () => void;
  readonly children?: ReactNode;
}) {
  const { report, recovered, draft, keepDraft } = useSession();
  const id = useId();
  const [body, setBody] = useState(() => draft(draftKey) ?? initial);
  const [sending, setSending] = useState(false);
  const [failure, setFailure] = useState<ApiErrorKind>();
  const ready = body.trim() !== '' && !sending;

  const write = (next: string) => {
    setBody(next);
    keepDraft(draftKey, next);
  };

  const send = async () => {
    if (!ready) return;
    setSending(true);
    setFailure(undefined);
    try {
      await onSubmit(body.trim());
      write('');
      recovered();
    } catch (error) {
      report(error);
      setFailure(errorKind(error));
    }
    setSending(false);
  };

  const keyed = (event: KeyboardEvent) => {
    if (event.key !== 'Enter' || !(event.metaKey || event.ctrlKey)) return;
    event.preventDefault();
    void send();
  };

  return (
    <form
      className="comment-form"
      onSubmit={(event) => {
        event.preventDefault();
        void send();
      }}
    >
      {children}
      <label htmlFor={id} className="visually-hidden">
        {label}
      </label>
      <textarea
        id={id}
        rows={3}
        placeholder={label}
        value={body}
        onChange={(event) => write(event.target.value)}
        onKeyDown={keyed}
      />
      {failure !== undefined && (
        <p className="error" role="alert">
          보내지 못했습니다. 적은 글은 그대로 있습니다. {failureText(failure)}
        </p>
      )}
      <div className="actions">
        {onCancel !== undefined && (
          <button
            type="button"
            onClick={() => {
              keepDraft(draftKey, '');
              onCancel();
            }}
          >
            취소
          </button>
        )}
        <button type="submit" className="primary" disabled={!ready}>
          {sending ? '보내는 중' : submit}
        </button>
      </div>
    </form>
  );
}
