import { describe, expect, it } from 'vitest';
import type { Part, PartInput } from './kit';
import { filledInputs } from './kit';
import { samplesOf } from './sample';

const input = (name: string, type: PartInput['type'], extra: Partial<PartInput> = {}): PartInput => ({
  name,
  type,
  options: [],
  required: false,
  ...extra,
});
const button: Part = {
  id: 'button',
  name: '버튼',
  role: 'ACTION',
  whenToUse: '',
  whenNotToUse: '',
  states: ['DEFAULT', 'BUSY'],
  inputs: [
    input('label', 'TEXT', { required: true }),
    input('error', 'TEXT'),
    input('tone', 'CHOICE', { options: ['plain', 'danger'], default: 'plain' }),
    input('wide', 'FLAG'),
  ],
  slots: [{ name: 'icon', accepts: ['MEDIA'] }],
};

describe('부품 견본', () => {
  const samples = samplesOf(button, 'photo').map(({ name, element }) =>
    element.type === 'part' ? { name, state: element.state, inputs: element.inputs } : null,
  );

  it('상태와 선택지를 모두 보이고, 기본 모습에는 꼭 채울 값만 넣는다', () => {
    expect(samples).toEqual([
      { name: '기본', state: 'DEFAULT', inputs: { label: 'label' } },
      { name: '처리 중', state: 'BUSY', inputs: { label: 'label' } },
      { name: 'tone: danger', state: 'DEFAULT', inputs: { label: 'label', tone: 'danger' } },
      { name: 'wide', state: 'DEFAULT', inputs: { label: 'label', wide: true } },
      { name: '입력값을 모두 채움', state: 'DEFAULT', inputs: { label: 'label', error: 'error' } },
    ]);
  });
});

describe('입력값의 기본값', () => {
  it('생략한 값은 기본값으로 채우고 비운 글자와 꺼진 값은 없는 것으로 본다', () => {
    const filled = filledInputs(button, { label: '', wide: false, constructor: 'x' });
    expect([...filled]).toEqual([['tone', 'plain']]);
    expect(filledInputs(button, { tone: 'danger' }).get('tone')).toBe('danger');
  });
});
