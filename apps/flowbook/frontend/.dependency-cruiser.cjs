/**
 * 계층 규칙. 도메인은 순수하고, 어댑터는 가장자리에 있고, config만 조립한다. 이유는 docs/frontend.md에 있다.
 */
const TEST = '(\\.test\\.tsx?$|^src/test-support/)';

module.exports = {
  forbidden: [
    {
      name: 'no-circular',
      severity: 'error',
      from: {},
      to: { circular: true },
    },
    {
      name: 'production-not-to-test',
      severity: 'error',
      from: { pathNot: TEST },
      to: { path: TEST },
    },
    {
      name: 'domain-is-pure',
      comment: '도메인은 npm 패키지와 다른 계층을 모른다. 서버와 함께 읽는 허용 목록만 예외다.',
      severity: 'error',
      from: { path: '^src/domain/', pathNot: TEST },
      to: { pathNot: ['^src/domain/', '^\\.\\./look/allowed\\.json$'] },
    },
    {
      name: 'application-only-domain',
      severity: 'error',
      from: { path: '^src/application/', pathNot: TEST },
      to: { pathNot: '^src/(domain|application)/' },
    },
    {
      name: 'ui-not-to-outbound',
      comment: '화면은 application의 포트로만 서버를 부른다.',
      severity: 'error',
      from: { path: '^src/adapters/inbound/', pathNot: TEST },
      to: { path: '^src/(adapters/outbound|config|fake)/' },
    },
    {
      name: 'outbound-only-ports-and-domain',
      severity: 'error',
      from: { path: '^src/adapters/outbound/', pathNot: TEST },
      to: { path: '^src/(adapters/inbound|config|fake)/' },
    },
    {
      name: 'fake-server-only-from-entry',
      comment: '예제 데이터가 운영 빌드에 들어가지 않게 진입점의 조건부 import로만 부른다.',
      severity: 'error',
      from: { pathNot: ['^src/fake/', '^src/main\\.tsx$', TEST] },
      to: { path: '^src/fake/' },
    },
    {
      name: 'only-entry-wires',
      severity: 'error',
      from: { pathNot: ['^src/config/', '^src/fake/', '^src/main\\.tsx$', TEST] },
      to: { path: '^src/config/' },
    },
    {
      name: 'not-to-unresolvable',
      severity: 'error',
      from: {},
      to: { couldNotResolve: true },
    },
  ],
  options: {
    doNotFollow: { path: 'node_modules' },
    tsPreCompilationDeps: true,
    tsConfig: { fileName: 'tsconfig.app.json' },
    enhancedResolveOptions: {
      exportsFields: ['exports'],
      conditionNames: ['import', 'require', 'node', 'default', 'types'],
      mainFields: ['module', 'main', 'types', 'typings'],
    },
  },
};
