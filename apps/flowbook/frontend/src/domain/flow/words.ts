import type {
  Finding,
  Flow,
  FlowNode,
  Frame,
  NodeKind,
  Opening,
  Outcome,
  ScreenContent,
  Stage,
  StateKind,
  Transition,
  Trigger,
} from './flow';
import { nodeOf } from './flow';
import type { FindingKind } from './review';

/* 저장과 도구 응답에 나가는 이름을 사람이 읽을 말로 바꾼다. 모르는 이름은 숨기지 않고 원문을 보여 준다. */

export const nodeKinds: Readonly<Record<NodeKind, string>> = {
  START: '시작',
  SCREEN: '화면',
  STATE: '상태',
  DECISION: '판단',
  PROCESS: '처리',
  EXTERNAL: '외부',
  END: '끝',
};

export const stateKinds: Readonly<Record<StateKind, string>> = {
  LOADING: '불러오는 중',
  EMPTY: '비어 있음',
  FAILED: '불러오기 실패',
  INPUT_ERROR: '입력 오류',
  SUBMITTING: '제출 중',
  SUBMIT_FAILED: '제출 실패',
  OTHER: '그 밖의 상태',
};

export const screenContents: Readonly<Record<ScreenContent, string>> = {
  LIST: '목록 화면',
  DETAIL: '상세 화면',
  FORM: '입력 화면',
  NONE: '화면',
};

export const triggers: Readonly<Record<Trigger, string>> = {
  USER: '사용자가 누름',
  SYSTEM: '시스템',
  TIME: '시간이 지남',
  EXTERNAL: '외부 서비스',
};

export const outcomes: Readonly<Record<Outcome, string>> = {
  NEXT: '다음',
  SUCCESS: '성공',
  FAILURE: '실패',
  NONE: '결과 없음',
  DENIED: '거절',
  CANCELLED: '취소',
  OTHERWISE: '나머지',
};

export const openings: Readonly<Record<Opening, string>> = {
  PAGE: '새 화면',
  IN_PLACE: '그 자리에서 바뀜',
  SHEET: '시트로 열림',
  POPUP: '팝업으로 열림',
  CLOSE: '닫고 돌아감',
  NEW_WINDOW: '새 창',
};

export const stages: Readonly<Record<Stage, string>> = {
  DESIGN: '설계 중',
  SCREENS: '화면 그리는 중',
  COMPLETE: '완성',
};

export const frames: Readonly<Record<Frame, string>> = {
  PHONE: '휴대전화',
  TABLET: '태블릿',
  DESKTOP: '데스크톱',
};

const roles: Readonly<Record<string, string>> = {
  ACTION: '동작 버튼',
  LINK: '링크',
  INPUT: '입력칸',
  CHOICE: '선택',
  NAVIGATION: '탐색',
  HEADING: '제목',
  BODY: '본문',
  MEDIA: '이미지와 영상',
  LIST: '목록',
  TABLE: '표',
  FORM: '양식',
  DIALOG: '대화상자',
  ALERT: '알림',
  CHART: '차트',
  GROUP: '묶음',
  LAYOUT: '배치',
};

export function roleName(role: string): string {
  return roles[role] ?? role;
}

/** 자리가 받는 부품. 역할을 모두 받으면 줄여 적는다. */
export function acceptedNames(accepts: readonly string[]): string {
  return Object.keys(roles).every((role) => accepts.includes(role))
    ? '모든 부품'
    : accepts.map(roleName).join(', ');
}

/** 상태는 어떤 상태인지, 화면은 무엇을 담는지까지 적는다. */
export function kindName(node: FlowNode): string {
  if (node.kind === 'STATE') return `상태: ${stateKinds[node.state ?? 'OTHER']}`;
  return node.kind === 'SCREEN' ? screenContents[node.content] : nodeKinds[node.kind];
}

type Explain = (values: readonly string[], flow: Flow) => string;

const missingState = (state: string) => () => `${state} 상태가 없습니다.`;

const findings: Readonly<Record<string, Explain>> = {
  START_MISSING: () => '시작이 없습니다.',
  END_MISSING: () => '끝이 없습니다.',
  UNREACHABLE: () => '시작에서 여기까지 올 수 있는 길이 없습니다.',
  NO_WAY_TO_END: () => '여기서 끝까지 갈 수 있는 길이 없습니다.',
  TARGET_MISSING: ([to = '']) => `도착할 노드가 그래프에 없습니다: ${to}`,
  USER_TRANSITION_WITHOUT_SCREEN: () => '화면이 없는 노드라 사용자가 누를 수 없습니다.',
  TOO_FEW_BRANCHES: () => '판단에 갈래가 두 개 이상 필요합니다.',
  OTHERWISE_MISSING: () => '어디에도 해당하지 않을 때 갈 나머지 갈래가 없습니다.',
  OTHERWISE_REPEATED: () => '나머지 갈래가 둘 이상입니다.',
  SUCCESS_MISSING: () => '성공했을 때 갈 곳이 없습니다.',
  FAILURE_MISSING: () => '실패했을 때 갈 곳이 없습니다.',
  LOADING_STATE_MISSING: missingState('불러오는 중'),
  EMPTY_STATE_MISSING: missingState('비어 있음'),
  FAILED_STATE_MISSING: missingState('불러오기 실패'),
  INPUT_ERROR_STATE_MISSING: missingState('입력 오류'),
  SUBMITTING_STATE_MISSING: missingState('제출 중'),
  SUBMIT_FAILED_STATE_MISSING: missingState('제출 실패'),
  CLOSE_MISSING: () => '팝업이나 시트인데 사용자가 닫을 수 없습니다.',
  USER_ACTION_MISSING: () => '사용자가 누를 수 있는 것이 보이지 않아 갇힙니다.',
  KIT_MISSING: () => '쓸 디자인 시스템 버전을 정하지 않았습니다.',
  ROLE_MISSING: (values) => `디자인 시스템에 필요한 부품이 없습니다: ${values.map(roleName).join(', ')}`,
  BODY_MISSING: () => '아직 화면을 그리지 않았습니다.',
  TRANSITION_NOT_CONNECTED: () => '이 이동을 일으킬 요소가 화면에 없습니다.',
  STATE_WITHOUT_SCREEN: ([screen = '']) => `상태의 주인 화면이 없습니다: ${screen}`,
  TRANSITION_FROM_END: () => '끝에서 나가는 이동이 있습니다.',
  INVALID_ID: () => 'ID에 쓸 수 없는 글자가 있습니다.',
  DUPLICATE_ID: () => '같은 ID가 둘 이상 있습니다.',
  UNKNOWN_ID: () => '없는 노드나 요소를 가리킵니다.',
  BODY_NOT_ALLOWED: () => '화면을 그릴 수 없는 노드에 화면이 붙어 있습니다.',
  SCREEN_BODY_MISSING: () => '주인 화면을 그리지 않아 이 상태를 그릴 수 없습니다.',
  BODY_TOO_DEEP: () => '요소가 너무 깊게 겹쳐 있습니다.',
  EMPTY_BODY: () => '화면에 보이는 내용이 없습니다.',
  SAME_AS_SCREEN: () => '주인 화면과 똑같이 보입니다.',
  UNKNOWN_PART: ([part = '']) => `디자인 시스템에 없는 부품입니다: ${part}`,
  UNKNOWN_INPUT: () => '부품이 받지 않는 입력값입니다.',
  INPUT_MISMATCH: (values) => `입력값의 형식이 다릅니다. 받을 수 있는 값: ${values.join(', ')}`,
  INPUT_MISSING: () => '꼭 채워야 하는 입력값이 비어 있습니다.',
  UNKNOWN_SLOT: () => '부품에 없는 자리입니다.',
  ROLE_NOT_ACCEPTED: (values) =>
    `이 자리에 넣을 수 없는 부품입니다. 넣을 수 있는 것: ${values.map(roleName).join(', ')}`,
  CONNECTION_MISSING: () => '눌러도 아무 일이 없고, 그 이유도 적혀 있지 않습니다.',
  FOREIGN_TRANSITION: () => '이 노드에서 나가지 않는 이동에 연결했습니다.',
  EXEMPTION_REASON_MISSING: () => '직접 그린 이유가 적혀 있지 않습니다.',
  EXEMPTION_REVIEW_MISSING: () => '직접 그리기 전에 살펴본 부품이 적혀 있지 않습니다.',
  EXEMPTION_EMPTY: () => '직접 그린 요소에 내용이 없습니다.',
  EXEMPTION_RATIO_EXCEEDED: ([pieces = '', total = '']) =>
    `직접 그린 것이 10%를 넘습니다. 보이는 요소 ${total}개 가운데 ${pieces}개입니다.`,
  EXEMPTION_REPEATED: (screens, flow) =>
    `같은 모양을 여러 화면에 되풀이해 그렸습니다: ${screens.map((id) => nodeName(flow, id)).join(', ')}. 부품으로 만들지 판단해 주세요.`,
};

export function explain(finding: Finding, flow: Flow): string {
  const known = findings[finding.rule];
  if (known !== undefined) return known(finding.values, flow);
  return `지키지 않은 규칙: ${[finding.rule, ...finding.values].join(' ')}`;
}

/** 건너뛴 검사의 이름. 빠졌을 때의 문장을 그대로 쓴다. */
export function ruleName(rule: string, flow: Flow): string {
  return explain({ rule, at: [], values: [] }, flow).replace(/\.$/, '');
}

export function nodeName(flow: Flow, id: string): string {
  return nodeOf(flow, id)?.name ?? id;
}

/** 위치를 사람이 읽을 말로 적는다. 두 번째 ID는 이동일 수도 요소일 수도 있다. */
export function describePlace(finding: Finding, flow: Flow): string {
  const [id, inner] = finding.at;
  if (id === undefined) return '흐름 전체';
  const transition = nodeOf(flow, id)?.go.find((candidate) => candidate.id === inner);
  if (inner === undefined) return nodeName(flow, id);
  return `${nodeName(flow, id)} › ${transition === undefined ? `요소 ${inner}` : transitionLabel(transition)}`;
}

export function transitionLabel(transition: Transition): string {
  return transition.label.trim() === '' ? transition.id : transition.label;
}

export function findingsAt<T extends Finding>(all: readonly T[], node: string, inner?: string): readonly T[] {
  return all.filter(({ at }) => at[0] === node && (inner === undefined || at[1] === inner));
}

/** 지적을 네 가지로 나눈다. 앞의 둘은 고쳐야 하고, 뒤의 둘은 남은 일과 참고다. */
export const findingKinds: Readonly<Record<FindingKind, string>> = {
  GAP: '빈틈',
  VIOLATION: '규칙 위반',
  REMAINING: '남은 일',
  WARNING: '참고',
};
