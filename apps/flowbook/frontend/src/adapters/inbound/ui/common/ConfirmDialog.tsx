import { useEffect, useRef } from 'react';

/** 브라우저의 대화상자를 써서 초점 가두기와 Esc 닫기를 맡긴다. 닫으면 열었던 요소로 초점이 돌아간다. */
export function ConfirmDialog({
  title,
  children,
  confirm,
  onConfirm,
  onClose,
}: {
  readonly title: string;
  readonly children: string;
  readonly confirm: string;
  readonly onConfirm: () => void;
  readonly onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  return (
    <dialog ref={dialog} className="confirm" aria-label={title} onClose={onClose}>
      <h2>{title}</h2>
      <p>{children}</p>
      <div className="actions">
        <button type="button" onClick={() => dialog.current?.close()}>
          취소
        </button>
        <button
          type="button"
          className="danger"
          onClick={() => {
            onConfirm();
            dialog.current?.close();
          }}
        >
          {confirm}
        </button>
      </div>
    </dialog>
  );
}
