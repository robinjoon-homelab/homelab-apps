import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './adapters/inbound/ui/app/App';
import { restoreThemePreference } from './adapters/inbound/ui/hooks/useTheme';
import { trackPointerInput } from './adapters/inbound/ui/hooks/useTouchInput';
import './adapters/inbound/ui/styles/global.css';
import { configureExcalidrawRuntime } from './config/excalidrawRuntime';
import { createHttpServices } from './config/httpServices';
import './config/productDesignSystem';
import type { Services } from './config/services';
import { ServicesProvider } from './config/ServicesContext';

async function servicesForEnvironment(): Promise<Services> {
  if (import.meta.env.VITE_FAKE_API === 'true') {
    const { createFakeServices } = await import('./config/fakeServices');
    return createFakeServices();
  }
  return createHttpServices();
}

async function boot(): Promise<void> {
  const root = document.getElementById('root');
  if (root === null) throw new Error('#root element is missing');
  restoreThemePreference();
  // From the first press on any page, so a tap that opens a document already tells it a finger opened it.
  trackPointerInput(window);
  configureExcalidrawRuntime(window, import.meta.env.DEV);
  const services = await servicesForEnvironment();
  createRoot(root).render(
    <StrictMode>
      <ServicesProvider services={services}>
        <App />
      </ServicesProvider>
    </StrictMode>,
  );
}

void boot();
