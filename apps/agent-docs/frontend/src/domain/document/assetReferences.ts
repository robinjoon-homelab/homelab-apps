import type { Block } from './block';

const ASSET_ID = '[\\da-f]{8}(?:-[\\da-f]{4}){3}-[\\da-f]{12}';

/**
 * 블록 어디에든 적힌 첨부 ID를 겹치지 않게 정렬해 돌려준다. 첨부가 아닌 UUID도 섞이므로, 이미 아는 첨부 ID가 본문에
 * 있는지 확인하는 데만 쓴다.
 */
export function writtenAssetIds(blocks: readonly Block[]): readonly string[] {
  const ids = JSON.stringify(blocks).match(new RegExp(ASSET_ID, 'gi')) ?? [];
  return [...new Set(ids.map((id) => id.toLowerCase()))].sort();
}

/** 서버가 정하는 첨부 ID 모양이다. 메모리 미리보기의 ID는 다르고 저장과 상관없이 열린다. */
export function isServerAssetId(id: string): boolean {
  return new RegExp(`^${ASSET_ID}$`, 'i').test(id);
}
