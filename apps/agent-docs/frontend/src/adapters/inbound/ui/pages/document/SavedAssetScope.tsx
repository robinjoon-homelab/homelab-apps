import type { ReactNode } from 'react';
import { createContext, useCallback, useContext, useMemo, useSyncExternalStore } from 'react';
import type { DocumentEditorSession } from '../../../../../application/document/editorSession';
import { useServices } from '../../../../../config/ServicesContext';
import { isServerAssetId, writtenAssetIds } from '../../../../../domain/document/assetReferences';

export const UNSAVED_IMAGE_TEXT = '저장이 끝나면 이미지가 보입니다.';

const SavedAssetsContext = createContext<ReadonlySet<string> | null>(null);

/**
 * 서버는 저장된 문서가 참조하는 첨부만 준다. 저장하기 전에 요청해 404를 받은 그림은 저장한 뒤에도 깨진 채 남으므로,
 * 이 안에서는 저장된 본문에 들어간 첨부만 주소를 받는다.
 */
export function SavedAssetScope({
  session,
  children,
}: {
  session: DocumentEditorSession;
  children: ReactNode;
}) {
  const base = useSyncExternalStore(session.subscribe, () => session.baseBlocks());
  // 첨부가 그대로인 저장에서 주소 함수가 바뀌면 캔버스가 첨부 글꼴을 다시 받는다.
  const key = useMemo(() => writtenAssetIds(base).join(' '), [base]);
  const saved = useMemo(() => new Set(key.split(' ')), [key]);
  return <SavedAssetsContext value={saved}>{children}</SavedAssetsContext>;
}

/** 캔버스에 그릴 첨부의 주소다. 저장이 끝나지 않아 아직 받을 수 없으면 빈 문자열이다. */
export function useDrawnAssetUrl(): (id: string) => string {
  const { assets } = useServices();
  const saved = useContext(SavedAssetsContext);
  return useCallback(
    (id) =>
      saved !== null && isServerAssetId(id) && !saved.has(id.toLowerCase()) ? '' : assets.contentUrl(id),
    [assets, saved],
  );
}
