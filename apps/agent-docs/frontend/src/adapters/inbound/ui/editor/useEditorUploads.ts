import { useRef, useState, type RefObject } from 'react';
import type { Editor } from '@tiptap/core';
import type { DocumentEditorSession } from '../../../../application/document/editorSession';
import { errorMessage } from '../common/States';

export type CheckedEditor = () => Editor;

export function useEditorUploads(
  editor: RefObject<Editor | null>,
  current: RefObject<{ readonly editable: boolean; readonly document: { readonly id: string } }>,
  session: DocumentEditorSession,
) {
  const pending = useRef(new Set<Promise<boolean>>());
  const started = useRef(0);
  const [problem, setProblem] = useState<string | null>(null);

  function track(work: (checked: CheckedEditor) => Promise<void>): Promise<void> {
    const original = editor.current;
    const documentId = current.current.document.id;
    const permitted = session.captureWriteAccess();
    const checked = () => {
      if (
        !original ||
        original !== editor.current ||
        original.isDestroyed ||
        !original.isEditable ||
        !current.current.editable ||
        current.current.document.id !== documentId ||
        !permitted()
      ) {
        throw new Error('문서나 편집 권한이 바뀌어 첨부를 적용하지 않았습니다.');
      }
      return original;
    };
    started.current++;
    setProblem(null);
    const request = work(checked);
    const result = request.then(
      () => true,
      (error: unknown) => {
        if (original === editor.current && documentId === current.current.document.id)
          setProblem(errorMessage(error));
        return false;
      },
    );
    pending.current.add(result);
    void result.then(() => pending.current.delete(result));
    // HTML replacement also needs the original failure in its own dialog.
    return request;
  }

  async function finish(save: () => Promise<boolean>): Promise<boolean> {
    const permitted = session.captureWriteAccess();
    const original = editor.current;
    const checkpoint = started.current;
    while (pending.current.size > 0) {
      const results = await Promise.all(pending.current);
      if (results.includes(false)) return false;
    }
    if (!original || original !== editor.current || !permitted() || !(await save())) return false;
    // An upload may have started while the editor was saving the previous body.
    return (
      original === editor.current &&
      permitted() &&
      checkpoint === started.current &&
      session.getState().status === 'saved'
    );
  }
  return { track, finish, problem, hasPending: () => pending.current.size > 0 };
}
