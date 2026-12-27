import type { ReactNode } from 'react';
import { createContext, use } from 'react';
import type { Backend } from '../../../../application/backend';

const BackendContext = createContext<Backend | null>(null);

export function BackendProvider({
  backend,
  children,
}: {
  readonly backend: Backend;
  readonly children: ReactNode;
}) {
  return <BackendContext value={backend}>{children}</BackendContext>;
}

export function useBackend(): Backend {
  const backend = use(BackendContext);
  if (backend === null) throw new Error('BackendProvider 안에서만 쓸 수 있다.');
  return backend;
}
