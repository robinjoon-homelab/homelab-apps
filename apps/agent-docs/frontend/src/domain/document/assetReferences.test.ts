import { expect, it } from 'vitest';
import type { Block } from './block';
import { isServerAssetId, writtenAssetIds } from './assetReferences';

const A = 'a8531642-891a-4952-a8c8-daed77c13b55';
const B = 'b8531642-891a-4952-a8c8-daed77c13b66';

function picture(id: string, node: Record<string, string>): Block {
  return {
    id,
    type: 'flowDesign',
    design: { id, kind: 'screen', root: { id: 'root', kind: 'box', ...node } },
  };
}

it('첨부가 적힌 자리와 순서가 달라도 같은 목록을 돌려준다', () => {
  const direct = [picture('scr0000001', { asset: B }), picture('scr0000002', { asset: A })];
  const inText = [picture('scr0000001', { value: `asset:${A.toUpperCase()}`, asset: B, svgAsset: B })];
  expect(writtenAssetIds(direct)).toEqual([A, B]);
  expect(writtenAssetIds(inText)).toEqual([A, B]);
});

it('서버가 만든 ID만 서버 첨부로 본다', () => {
  expect(isServerAssetId(A)).toBe(true);
  expect(isServerAssetId('asset-1c')).toBe(false);
  expect(isServerAssetId(`asset:${A}`)).toBe(false);
});
