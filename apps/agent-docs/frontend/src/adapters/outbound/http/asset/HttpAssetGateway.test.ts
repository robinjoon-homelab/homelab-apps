import { expect, it } from 'vitest';
import { HttpClient } from '../shared/httpClient';
import { HttpAssetGateway } from './HttpAssetGateway';

it('resolves immutable asset references in the document context and preserves standalone URLs', () => {
  const gateway = new HttpAssetGateway(
    new HttpClient({ cookies: () => '', fetch: () => Promise.reject(new Error('no request expected')) }),
  );
  expect(gateway.contentUrl('original', 'moved')).toBe('/api/documents/moved/assets/original/content');
  expect(gateway.contentUrl('original')).toBe('/api/assets/original/content');
});
