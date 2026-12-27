import { createHttpBackend } from '../adapters/outbound/http/httpBackend';
import type { Backend } from '../application/backend';
import { fakeFetch } from './fakeServer';
import samplePhoto from './sample-photo.svg';

export function createFakeBackend(): Backend {
  // 이미지는 브라우저가 직접 받아 가짜 서버를 거치지 않는다.
  return { ...createHttpBackend(fakeFetch), assetUrl: () => samplePhoto };
}
