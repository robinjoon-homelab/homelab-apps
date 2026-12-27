import { createHttpBackend } from '../adapters/outbound/http/httpBackend';
import type { Backend } from '../application/backend';

export function createBackend(): Backend {
  return createHttpBackend((path, init) => window.fetch(path, init));
}
