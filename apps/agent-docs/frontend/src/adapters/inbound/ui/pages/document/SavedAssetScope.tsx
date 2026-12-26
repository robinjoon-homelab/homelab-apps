import type { ReactNode } from 'react';
import { createContext, useCallback, useContext, useSyncExternalStore } from 'react';
import type { DocumentEditorSession } from '../../../../../application/document/editorSession';
import { useServices } from '../../../../../config/ServicesContext';
import { isServerAssetId } from '../../../../../domain/document/assetReferences';

export const UNSAVED_IMAGE_TEXT = '저장이 끝나면 이미지가 보입니다.';

const ServedAssetsContext = createContext<ReadonlySet<string> | null>(null);

/**
 * 서버는 저장된 본문이나 확정된 리비전이 참조하는 첨부만 준다. 그 전에 요청해 404를 받은 그림은 저장한 뒤에도 깨진 채
 * 남으므로, 이 안에서는 서버가 줄 수 있는 첨부만 주소를 받는다.
 */
export function SavedAssetScope({
  session,
  children,
}: {
  session: DocumentEditorSession;
  children: ReactNode;
}) {
  // 첨부가 그대로인 저장에서는 같은 집합이 온다. 집합이 바뀌면 캔버스가 첨부 글꼴을 다시 받는다.
  const served = useSyncExternalStore(session.subscribe, () => session.servedAssets());
  return <ServedAssetsContext value={served}>{children}</ServedAssetsContext>;
}

/** 캔버스에 그릴 첨부의 주소다. 저장이 끝나지 않아 아직 받을 수 없으면 빈 문자열이다. */
export function useDrawnAssetUrl(): (id: string) => string {
  const { assets } = useServices();
  const served = useContext(ServedAssetsContext);
  return useCallback(
    (id) =>
      served !== null && isServerAssetId(id) && !served.has(id.toLowerCase()) ? '' : assets.contentUrl(id),
    [assets, served],
  );
}
