import type { FlowElement } from '../flow/flow';
import type { InputValue, Part, PartInput, PartState } from './kit';

export const stateNames: Readonly<Record<PartState, string>> = {
  DEFAULT: '기본',
  DISABLED: '비활성',
  ERROR: '오류',
  BUSY: '처리 중',
  SELECTED: '선택됨',
};

export interface Sample {
  readonly name: string;
  readonly element: FlowElement;
}

/**
 * 디자인 시스템 화면에서 보여 줄 부품의 모습. 상태를 모두, 선택지는 하나씩 바꿔 가며 보인다.
 * 꼭 채워야 하는 값만 넣는다. 오류 문구 같은 선택 값까지 늘 넣으면 기본 모습이 오류처럼 보인다.
 */
export function samplesOf(part: Part, asset: string): readonly Sample[] {
  // 서버는 기본 말고 더 갖춘 상태만 알려 준다.
  const states = new Set<PartState>(['DEFAULT', ...part.states]);
  const inputs = fillings(part, asset, (input) => input.required);
  const optional = part.inputs.some((input) => !input.required && fills(input));
  return [
    ...[...states].map((state) => sample(part, stateNames[state], inputs, state)),
    ...part.inputs.flatMap((input) => variations(part, input, inputs)),
    ...(optional
      ? [
          sample(
            part,
            '입력값을 모두 채움',
            fillings(part, asset, () => true),
          ),
        ]
      : []),
  ];
}

type Inputs = Readonly<Record<string, InputValue>>;

function fills(input: PartInput): boolean {
  return input.type === 'TEXT' || input.type === 'IMAGE';
}

/** 글자에는 입력값의 이름을 넣어 어디에 보이는지 알 수 있게 한다. */
function fillings(part: Part, asset: string, wanted: (input: PartInput) => boolean): Inputs {
  return Object.fromEntries(
    part.inputs
      .filter((input) => fills(input) && wanted(input))
      .map((input) => [input.name, input.type === 'IMAGE' ? { asset } : (input.default ?? input.name)]),
  );
}

function variations(part: Part, input: PartInput, inputs: Inputs): readonly Sample[] {
  if (input.type === 'FLAG') return [sample(part, input.name, { ...inputs, [input.name]: true })];
  return input.options
    .filter((option) => option !== input.default)
    .map((option) => sample(part, `${input.name}: ${option}`, { ...inputs, [input.name]: option }));
}

function sample(part: Part, name: string, inputs: Inputs, state: PartState = 'DEFAULT'): Sample {
  const slots = Object.fromEntries(part.slots.map((slot) => [slot.name, [slotNote(slot.name)]]));
  return {
    name,
    element: {
      type: 'part',
      el: 'sample',
      part: part.id,
      state,
      inputs,
      slots,
      go: [],
      repeat: false,
      hidden: false,
    },
  };
}

function slotNote(name: string): FlowElement {
  return {
    type: 'exception',
    el: `slot-${name}`,
    reason: '',
    tried: [],
    pieces: [{ kind: 'TEXT', content: `자리: ${name}` }],
    go: [],
    hidden: false,
  };
}
