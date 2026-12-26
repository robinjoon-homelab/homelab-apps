import { useEffect, useState } from 'react';
import type { NavigationUseCases } from '../../../../application/navigation/navigationUseCases';
import { errorMessage } from '../common/States';
import { useToast } from '../common/Toast';
import { useLoad } from '../hooks/useLoad';

export function useRecordDocumentView(navigation: NavigationUseCases, documentId: string): void {
  useEffect(() => {
    void navigation.recordView(documentId).catch(() => {
      /* Visit telemetry must not block reading. */
    });
  }, [navigation, documentId]);
}

export function FavoriteButton({
  navigation,
  documentId,
}: {
  navigation: NavigationUseCases;
  documentId: string;
}) {
  const toast = useToast();
  const favorites = useLoad(`favorites:${documentId}`, () => navigation.isFavorite(documentId));
  const [busy, setBusy] = useState(false);
  const enabled = favorites.state === 'ready' && favorites.data;
  async function toggle(): Promise<void> {
    setBusy(true);
    try {
      await navigation.favorite(documentId, !enabled);
      favorites.reload();
    } catch (failure) {
      toast(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  }
  return (
    <button
      type="button"
      className="btn btn-small btn-ghost"
      disabled={busy || favorites.state !== 'ready'}
      onClick={() => {
        void toggle();
      }}
    >
      {enabled ? '즐겨찾기 해제' : '즐겨찾기'}
    </button>
  );
}
