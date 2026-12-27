// @vitest-environment jsdom
import { beforeEach, describe, expect, it } from 'vitest';
import { rememberPlace, restorePlace } from './returnPlace';

const open = (path: string) => window.history.replaceState(null, '', path);
const here = () => window.location.pathname + window.location.search;

describe('로그인하고 돌아올 자리', () => {
  beforeEach(() => window.sessionStorage.clear());

  it('첫 화면으로 돌아오면 보던 자리를 한 번만 다시 연다', () => {
    open('/flows/f1?node=editor');
    rememberPlace();
    open('/');
    restorePlace();
    expect(here()).toBe('/flows/f1?node=editor');
    open('/');
    restorePlace();
    expect(here()).toBe('/');
  });

  it('다른 주소를 직접 열었으면 그 주소를 지키고 적어 둔 자리는 버린다', () => {
    open('/flows/f1');
    rememberPlace();
    open('/connections');
    restorePlace();
    expect(here()).toBe('/connections');
    open('/');
    restorePlace();
    expect(here()).toBe('/');
  });
});
