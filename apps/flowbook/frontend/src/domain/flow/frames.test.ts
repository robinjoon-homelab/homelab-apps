import { expect, it } from 'vitest';
import guide from '../../../../src/main/resources/grammar/look.md?raw';
import { frameSizes } from './flow';

// 에이전트는 화면 틀의 크기를 이 안내로만 안다. 어긋나면 화면 아래가 비거나 넘친다.
it('에이전트에게 알려 주는 틀의 크기는 실제로 그리는 크기와 같다', () => {
  for (const { width, height } of Object.values(frameSizes)) expect(guide).toContain(`${width}x${height}`);
});
