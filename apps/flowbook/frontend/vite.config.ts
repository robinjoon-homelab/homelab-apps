import { fileURLToPath } from 'node:url';
import babel from '@rolldown/plugin-babel';
import react, { reactCompilerPreset } from '@vitejs/plugin-react';
import type { Plugin } from 'vite';
import { defineConfig } from 'vitest/config';

const at = (path: string) => fileURLToPath(new URL(path, import.meta.url));
const look = at('../look');
// 공통 토큰은 생성기가 다른 앱에도 주는 파일을 그대로 읽는다. 사본을 만들면 생성기가 갱신하지 못한다.
const commonStyles = at('../../../platform/thymeleaf-kit/src/main/resources/static/ui');
const backend = 'http://localhost:8080';
const proxiedPaths = ['/api', '/oauth2', '/oauth', '/login', '/logout', '/mcp', '/.well-known'];

/** 서버가 화면에 붙이는 정책과 같다. 서버의 값은 config/SecurityConfig.kt에 있다. */
const pagePolicy = [
  "default-src 'none'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self'",
  "font-src 'self'",
  "connect-src 'self'",
  "base-uri 'none'",
  "form-action 'self'",
  "frame-ancestors 'none'",
].join('; ');

/** 빌드한 화면을 `vite preview`로 볼 때 운영과 같은 정책을 건다. 개발 서버는 HMR이 인라인 코드를 넣어 걸 수 없다. */
function previewPolicy(): Plugin {
  return {
    name: 'preview-policy',
    configurePreviewServer(server) {
      server.middlewares.use((_request, response, next) => {
        response.setHeader('Content-Security-Policy', pagePolicy);
        next();
      });
    },
  };
}

export default defineConfig({
  plugins: [react(), babel({ presets: [reactCompilerPreset()] }), previewPolicy()],
  resolve: { alias: { '@common': commonStyles } },
  server: {
    fs: { allow: ['.', look, commonStyles] },
    proxy: Object.fromEntries(proxiedPaths.map((path) => [path, { target: backend, changeOrigin: false }])),
  },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    // 작은 그림을 data: 주소로 넣으면 이미지 정책에 걸린다.
    assetsInlineLimit: 0,
  },
  test: {
    include: ['src/**/*.test.{ts,tsx}'],
    environment: 'node',
    // 캐시는 import.meta.glob이 찾은 파일 목록까지 담아서, 서버 테스트가 응답 예시를 다시 만들어도 옛 목록을 쓴다.
    fsModuleCache: false,
  },
});
