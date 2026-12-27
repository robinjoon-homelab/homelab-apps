import { expect, it } from 'vitest';
import { flow, node } from '../../test-support/flows';
import { nodesNamed } from './find';

const all = flow([
  node('a', 'SCREEN', [], { name: '새 메모 쓰기' }),
  node('b', 'PROCESS', [], { name: '메모 저장' }),
  node('c', 'SCREEN', [], { name: 'Home' }),
]);
const names = (text: string) => nodesNamed(all, text).map(({ name }) => name);

it('띄어쓰기와 대소문자가 달라도 찾고 그 글자로 시작하는 이름을 앞에 둔다', () => {
  expect(names('메모')).toEqual(['메모 저장', '새 메모 쓰기']);
  expect(names('새메모')).toEqual(['새 메모 쓰기']);
  expect(names('hO')).toEqual(['Home']);
  // 맥에서 복사한 이름은 자모가 나뉘어 있다.
  expect(names('메모 저장'.normalize('NFD'))).toEqual(['메모 저장']);
  expect(names('없는 이름')).toEqual([]);
  expect(names(' ')).toHaveLength(3);
});
