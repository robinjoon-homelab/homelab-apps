import { fileURLToPath } from 'node:url';
import babel from '@rolldown/plugin-babel';
import react, { reactCompilerPreset } from '@vitejs/plugin-react';
import type { Plugin } from 'vite';
import { defineConfig } from 'vitest/config';

const designSystems = fileURLToPath(new URL('../../../platform/design-systems', import.meta.url));
const backend = 'http://localhost:8080';
const proxiedPaths = ['/api', '/oauth2', '/login/oauth2', '/logout', '/oauth/token', '/mcp', '/.well-known'];

/**
 * The production page policy (font-src and connect-src kept on this origin) on the dev server too, widened only by
 * the HMR socket of this dev host.
 */
function devPagePolicy(): Plugin {
  return {
    name: 'agent-docs-dev-page-policy',
    apply: 'serve',
    configureServer(server) {
      server.middlewares.use((request, response, next) => {
        const host = request.headers.host;
        const connect = ["'self'", ...(host === undefined ? [] : [`ws://${host}`])];
        response.setHeader(
          'Content-Security-Policy',
          `font-src 'self' data:; connect-src ${connect.join(' ')}`,
        );
        next();
      });
    },
  };
}

export default defineConfig({
  plugins: [react(), babel({ presets: [reactCompilerPreset()] }), devPagePolicy()],
  resolve: { alias: { '@design-systems': designSystems } },
  server: {
    fs: { allow: ['.', designSystems] },
    proxy: Object.fromEntries(proxiedPaths.map((path) => [path, { target: backend, changeOrigin: false }])),
  },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
  },
  test: {
    // Previews and layout tests read a stylesheet as text. Vitest's default CSS stub would erase it.
    css: { include: [/platform[/\\]design-systems[/\\]/, /\.css\?raw$/] },
    include: ['src/**/*.test.{ts,tsx}'],
    environment: 'node',
  },
});
