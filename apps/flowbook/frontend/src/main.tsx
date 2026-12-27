import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './adapters/inbound/ui/app/App';
import { restorePlace } from './adapters/inbound/ui/common/returnPlace';
import { restoreTheme } from './adapters/inbound/ui/common/theme';
import './adapters/inbound/ui/styles/global.css';
import type { Backend } from './application/backend';
import { createBackend } from './config/createBackend';

async function backendForBuild(): Promise<Backend> {
  // 빌드할 때 값이 정해지므로 운영 빌드에서는 이 가지와 예제 데이터가 통째로 빠진다.
  if (import.meta.env.VITE_FAKE_API === 'true') {
    const { createFakeBackend } = await import('./fake/createFakeBackend');
    return createFakeBackend();
  }
  return createBackend();
}

async function start(): Promise<void> {
  const root = document.getElementById('root');
  if (root === null) throw new Error('#root가 없다.');
  restoreTheme();
  restorePlace();
  const backend = await backendForBuild();
  createRoot(root).render(
    <StrictMode>
      <App backend={backend} />
    </StrictMode>,
  );
}

void start();
