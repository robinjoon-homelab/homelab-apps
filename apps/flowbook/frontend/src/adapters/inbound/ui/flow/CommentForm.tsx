import type { KeyboardEvent, ReactNode } from 'react';
import { useId, useState } from 'react';
import type { ApiErrorKind } from '../../../../application/apiError';
import { errorKind } from '../../../../application/apiError';
import { failureText } from '../common/parts';
import { useSession } from '../common/session';

/** 보내지 못하면 적은 글을 그대로 두고 이유를 보여 준다. */
export function CommentForm({
  label,
  submit,
  body,
  blocked = false,
  onWrite,
  onSubmit,
  onCancel,
  children,
}: {
  readonly label: string;
  readonly submit: string;
  readonly body: string;
  /** 글이 있어도 보내면 안 되는 사정이 있다. 이유는 부르는 쪽이 보여 준다. */
  readonly blocked?: boolean;
  readonly onWrite: (body: string) => void;
  readonly onSubmit: (body: string) => Promise<void>;
  readonly onCancel?: () => void;
  readonly children?: ReactNode;
}) {
  const { report, recovered } = useSession();
  const id = useId();
  const [sending, setSending] = useState(false);
  const [failure, setFailure] = useState<ApiErrorKind>();
  const ready = body.trim() !== '' && !sending && !blocked;

  const send = async () => {
    if (!ready) return;
    setSending(true);
    setFailure(undefined);
    try {
      await onSubmit(body.trim());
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
        readOnly={sending}
        onChange={(event) => onWrite(event.target.value)}
        onKeyDown={keyed}
      />
      {failure !== undefined && (
        <p className="error" role="alert">
          보내지 못했습니다. 적은 글은 그대로 있습니다. {failureText(failure)}
        </p>
      )}
      <div className="actions">
        {onCancel !== undefined && (
          <button type="button" disabled={sending} onClick={onCancel}>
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
