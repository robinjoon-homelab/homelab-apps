/*
 * 노드 100개, 이동 400개쯤 되는 흐름. 그래프를 걸러 보는 기능과 그 시간을 확인하는 데 쓴다. 화면마다 상태가 많고, 여러
 * 화면이 서로 이어져 실제 앱처럼 얽힌다.
 */

type Json = Record<string, unknown>;

const move = (id: string, to: string, label: string, extra: Json = {}): Json => ({ id, to, label, ...extra });
const auto = (id: string, to: string, label: string, on: string): Json =>
  move(id, to, label, { by: 'SYSTEM', on });

interface Screen {
  readonly id: string;
  readonly name: string;
  readonly content?: 'LIST' | 'DETAIL' | 'FORM';
  /** 서로 바꿔 볼 수 있는 모습. 정렬이나 탭 같은 것이다. */
  readonly looks?: readonly string[];
  readonly to: readonly (readonly [string, string, Json?])[];
}

const screens: readonly Screen[] = [
  {
    id: 'home',
    name: '홈',
    content: 'LIST',
    looks: ['추천', '새 상품', '많이 산 상품', '할인', '최근 본 상품'],
    to: [
      ['search', '찾기'],
      ['products', '모든 상품 보기'],
      ['product', '상품 고르기'],
      ['cart', '장바구니'],
      ['account', '내 정보'],
      ['notices', '알림'],
    ],
  },
  {
    id: 'search',
    name: '찾기',
    content: 'LIST',
    looks: ['최근 찾은 말', '이름순', '낮은 가격순', '별점순'],
    to: [
      ['product', '결과 고르기'],
      ['home', '홈'],
      ['cart', '장바구니'],
      ['filter', '조건 고르기', { open: 'SHEET' }],
    ],
  },
  {
    id: 'products',
    name: '상품 목록',
    content: 'LIST',
    looks: ['새로 나온 순', '낮은 가격순', '별점순', '사진 크게 보기', '품절 빼고 보기'],
    to: [
      ['product', '상품 고르기'],
      ['search', '찾기'],
      ['cart', '장바구니'],
      ['home', '홈'],
      ['filter', '조건 고르기', { open: 'SHEET' }],
    ],
  },
  { id: 'filter', name: '조건 고르기', content: 'FORM', to: [['products', '적용', { open: 'CLOSE' }]] },
  {
    id: 'product',
    name: '상품',
    content: 'DETAIL',
    looks: ['사진 보기', '설명 보기', '후기 보기', '문의 보기', '배송 안내', '색 고름', '크기 고름', '품절'],
    to: [
      ['cart', '장바구니에 담기'],
      ['checkout', '바로 사기'],
      ['products', '목록으로'],
      ['home', '홈'],
      ['review', '후기 쓰기', { open: 'SHEET' }],
      ['search', '비슷한 상품 찾기'],
    ],
  },
  { id: 'review', name: '후기 쓰기', content: 'FORM', to: [['product', '닫기', { open: 'CLOSE' }]] },
  {
    id: 'cart',
    name: '장바구니',
    content: 'LIST',
    looks: ['모두 고름', '일부만 고름', '쿠폰 씀'],
    to: [
      ['checkout', '주문하기'],
      ['product', '상품 보기'],
      ['home', '계속 둘러보기'],
      ['remove', '빼기', { open: 'POPUP' }],
    ],
  },
  { id: 'remove', name: '빼기 확인', to: [['cart', '취소', { open: 'CLOSE' }]] },
  {
    id: 'checkout',
    name: '주문서',
    content: 'FORM',
    looks: ['새 배송지', '카드로 결제', '계좌로 결제', '쿠폰 씀'],
    to: [
      ['cart', '장바구니로'],
      ['address', '배송지 바꾸기', { open: 'SHEET' }],
    ],
  },
  { id: 'address', name: '배송지', content: 'FORM', to: [['checkout', '닫기', { open: 'CLOSE' }]] },
  {
    id: 'orders',
    name: '주문 내역',
    content: 'LIST',
    looks: ['배송 중만', '취소한 것만', '올해 것만', '지난해 것만'],
    to: [
      ['order', '주문 보기'],
      ['product', '다시 사기'],
      ['account', '내 정보'],
      ['home', '홈'],
    ],
  },
  {
    id: 'order',
    name: '주문',
    content: 'DETAIL',
    looks: ['배송 지도 보기', '영수증 보기'],
    to: [
      ['orders', '내역으로'],
      ['product', '다시 사기'],
      ['review', '후기 쓰기', { open: 'SHEET' }],
    ],
  },
  {
    id: 'account',
    name: '내 정보',
    content: 'DETAIL',
    looks: ['알림 설정', '포인트 보기', '등급 보기', '쿠폰 보기'],
    to: [
      ['orders', '주문 내역'],
      ['address', '배송지 관리'],
      ['home', '홈'],
      ['cart', '장바구니'],
    ],
  },
  {
    id: 'notices',
    name: '알림',
    content: 'LIST',
    looks: ['읽지 않은 것만', '주문 알림만', '할인 알림만'],
    to: [
      ['orders', '주문 보기'],
      ['home', '홈'],
    ],
  },
];

const usual: Readonly<Record<string, readonly (readonly [string, string])[]>> = {
  LIST: [
    ['LOADING', '불러오는 중'],
    ['EMPTY', '비어 있음'],
    ['FAILED', '불러오기 실패'],
  ],
  DETAIL: [
    ['LOADING', '불러오는 중'],
    ['FAILED', '불러오기 실패'],
  ],
  FORM: [
    ['INPUT_ERROR', '잘못 적음'],
    ['SUBMITTING', '보내는 중'],
    ['SUBMIT_FAILED', '보내기 실패'],
  ],
};

/** 양식을 보낸 뒤 갈 곳. */
const sentTo: Readonly<Record<string, string>> = {
  filter: 'products',
  review: 'product',
  checkout: 'paying',
  address: 'checkout',
};

function nodesOf({ id, name, content, looks = [], to }: Screen): readonly Json[] {
  const go = to.map(([target, label, extra]) => move(`to-${target}`, target, label, extra));
  const lookId = (index: number) => `${id}-look-${index + 1}`;
  const change = (except: number) =>
    looks.flatMap((look, index) =>
      index === except ? [] : [move(`look-${index + 1}`, lookId(index), look)],
    );
  const states = (usual[content ?? ''] ?? []).map(([state, words]): Json => {
    const own = `${id}-${state.toLowerCase().replace('_', '-')}`;
    const next: Readonly<Record<string, readonly Json[]>> = {
      LOADING: [
        auto('loaded', id, '불러옴', 'SUCCESS'),
        ...(content === 'LIST' ? [auto('nothing', `${id}-empty`, '하나도 없음', 'NONE')] : []),
        auto('failed', `${id}-failed`, '불러오지 못함', 'FAILURE'),
      ],
      EMPTY: [move('look-around', 'home', '둘러보기')],
      FAILED: [move('retry', `${id}-loading`, '다시 불러오기')],
      INPUT_ERROR: [move('fix', `${id}-submitting`, '고쳐서 보내기')],
      SUBMITTING: [
        auto('sent', sentTo[id] ?? 'home', '보냄', 'SUCCESS'),
        auto('refused', `${id}-input-error`, '잘못 적은 것이 있음', 'DENIED'),
        auto('not-sent', `${id}-submit-failed`, '보내지 못함', 'FAILURE'),
      ],
      SUBMIT_FAILED: [move('again', `${id}-submitting`, '다시 보내기')],
    };
    return {
      id: own,
      kind: 'STATE',
      screen: id,
      state,
      name: `${name}: ${words}`,
      purpose: '',
      go: next[state],
    };
  });
  return [
    {
      id,
      kind: 'SCREEN',
      content: content ?? 'NONE',
      name,
      purpose: `${name}에서 할 일을 한다`,
      go: [...go, ...(content === 'FORM' ? [move('send', `${id}-submitting`, '보내기')] : []), ...change(-1)],
    },
    ...states,
    ...looks.map((look, index): Json => ({
      id: lookId(index),
      kind: 'STATE',
      screen: id,
      state: 'OTHER',
      name: `${name}: ${look}`,
      purpose: '',
      go: [...change(index), ...go.slice(0, 2), move('reset', id, '처음 모습으로')],
    })),
  ];
}

const between: readonly Json[] = [
  {
    id: 'start',
    kind: 'START',
    name: '앱 열기',
    purpose: '',
    go: [auto('open', 'signed-in', '열기', 'NEXT')],
  },
  {
    id: 'signed-in',
    kind: 'DECISION',
    name: '로그인했나?',
    purpose: '',
    go: [auto('yes', 'home-loading', '했음', 'SUCCESS'), auto('no', 'login', '안 했음', 'OTHERWISE')],
  },
  {
    id: 'login',
    kind: 'EXTERNAL',
    name: '계정 서비스',
    purpose: '',
    go: [
      move('returned', 'signed-in', '돌아옴', { by: 'EXTERNAL', on: 'SUCCESS' }),
      move('gave-up', 'end', '그만둠', { by: 'EXTERNAL', on: 'CANCELLED' }),
    ],
  },
  {
    id: 'removing',
    kind: 'PROCESS',
    name: '장바구니에서 빼기',
    purpose: '',
    go: [auto('removed', 'cart', '뺌', 'SUCCESS'), auto('kept', 'cart-failed', '빼지 못함', 'FAILURE')],
  },
  {
    id: 'paying',
    kind: 'EXTERNAL',
    name: '결제 회사',
    purpose: '',
    go: [
      move('paid', 'ordering', '결제함', { by: 'EXTERNAL', on: 'SUCCESS' }),
      move('declined', 'checkout-submit-failed', '거절됨', { by: 'EXTERNAL', on: 'FAILURE' }),
      move('timeout', 'checkout-submit-failed', '시간이 지남', { by: 'TIME', on: 'FAILURE' }),
    ],
  },
  {
    id: 'ordering',
    kind: 'PROCESS',
    name: '주문 만들기',
    purpose: '',
    go: [
      auto('ordered', 'orders', '주문함', 'SUCCESS'),
      auto('sold-out', 'cart', '그사이 품절됨', 'DENIED'),
      auto('broken', 'checkout-submit-failed', '만들지 못함', 'FAILURE'),
    ],
  },
  { id: 'end', kind: 'END', name: '앱 닫기', purpose: '' },
];

const extra: Readonly<Record<string, readonly Json[]>> = {
  remove: [move('confirm', 'removing', '빼기')],
  home: [move('leave', 'end', '앱 닫기', { open: 'CLOSE' })],
};

const withExtra = (node: Json): Json => ({
  ...node,
  go: [...((node.go as readonly Json[] | undefined) ?? []), ...(extra[String(node.id)] ?? [])],
});

export const shopNodes: readonly Json[] = [...between, ...screens.flatMap(nodesOf)].map(withExtra);

const put = (el: string, part: string, inputs: Json, more: Json = {}): Json => ({
  el,
  part,
  inputs,
  ...more,
});

/** 누를 수 있는 이동을 버튼으로 늘어놓은 화면. 상태에서는 주인 화면의 이동도 누를 수 있다. */
export const shopBodies = Object.fromEntries(
  shopNodes
    .filter((node) => node.kind === 'SCREEN' || node.kind === 'STATE')
    .map((node): readonly [string, Json] => {
      const owner = shopNodes.find((candidate) => candidate.id === node.screen);
      const own = (node.go as readonly Json[]).filter((next) => next.by === undefined);
      const lent = node.state === 'OTHER' ? ((owner?.go as readonly Json[] | undefined) ?? []) : [];
      const known = new Set(own.map((next) => next.id));
      const buttons = [...own, ...lent.filter((next) => !known.has(next.id))].map((next) =>
        put(`press-${String(next.id)}`, 'button', { label: next.label }, { go: [next.id] }),
      );
      const content = [put('heading', 'title', { text: node.name }), ...buttons];
      return [
        String(node.id),
        { parts: content.length, elements: [put('page', 'page', {}, { slots: { content } })] },
      ];
    }),
);
