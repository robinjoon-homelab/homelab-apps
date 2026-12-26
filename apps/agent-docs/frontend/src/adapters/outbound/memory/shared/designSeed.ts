import type { Block } from '../../../../domain/document/block';
import type { DesignObject, FlowDesignBlock } from '../../../../domain/document/designBlock';

const theme = { systemId: 'homelab', version: '0.4.0' };

function design(id: string, fields: DesignObject): FlowDesignBlock {
  return { id, type: 'flowDesign', design: { id, ...fields } };
}

function settings(id: string, idPrefix: string, nextScreen: number): FlowDesignBlock {
  return design(id, { kind: 'settings', modelVersion: 4, frame: 'phone', idPrefix, nextScreen, theme });
}

function placed(id: string, name: string, y: number, height: number, fields: DesignObject): DesignObject {
  return {
    id,
    name,
    accessibleName: name,
    size: { x: { mode: 'fixed', px: 354 }, y: { mode: 'fixed', px: height } },
    position: { mode: 'absolute', x: { start: 18 }, y: { start: y } },
    ...fields,
  };
}

function text(id: string, name: string, y: number, value: string): DesignObject {
  return placed(id, name, y, 32, { kind: 'text', text: value });
}

function library(id: string, y: number, height: number, component: string, label: string): DesignObject {
  return placed(id, label, y, height, {
    kind: 'box',
    layout: { mode: 'column' },
    children: [],
    library: { component, text: label },
  });
}

function screen(
  id: string,
  code: string,
  name: string,
  description: string,
  children: readonly DesignObject[],
): FlowDesignBlock {
  const root = { kind: 'box', id: 'canvas', name: '화면', layout: { mode: 'free' }, children };
  return design(id, { kind: 'screen', code, name, description, root });
}

function annotation(id: string, owner: string, node: string, name: string, description: string) {
  return design(id, {
    kind: 'annotation',
    screen: owner,
    name,
    description,
    enabled: true,
    target: { owner, node },
  });
}

/** Ids of the sign-in flow the example threads and revisions point at. */
export const SIGN_IN = { screen: 'signinscr1', button: 'signinann1', invited: 'signinscr2' };

export function signInBlocks(buttonDescription: string): Block[] {
  return [
    settings('signinset1', 'L', 3),
    screen(
      SIGN_IN.screen,
      'L-01',
      '로그인',
      '초대받은 사람만 들어온다. 초대 확인은 [초대 수락](doc:doc-invite)을 본다.',
      [
        text('title', '화면 제목', 120, 'Agent Docs'),
        text('guide', '안내 문구', 168, '초대받은 GitHub 계정으로 로그인하세요.'),
        library('button', 232, 44, 'wa-button', 'GitHub로 계속하기'),
      ],
    ),
    design('signinsta1', {
      kind: 'state',
      screen: SIGN_IN.screen,
      name: '초대 없음',
      description: '초대가 없는 계정이면 안내를 바꾸고 다시 로그인하게 한다.',
      changes: [],
    }),
    annotation(SIGN_IN.button, SIGN_IN.screen, 'button', 'GitHub로 계속하기', buttonDescription),
    screen(SIGN_IN.invited, 'L-02', '로그인 완료', '로그인하기 전에 보던 화면으로 돌아간다.', [
      text('welcome', '환영 문구', 120, '다시 오신 것을 환영합니다'),
    ]),
  ];
}

export function inviteBlocks(): Block[] {
  return [
    settings('inviteset1', 'I', 2),
    screen('invitescr1', 'I-01', '초대 수락', '초대한 사람과 역할을 보여 준 뒤 수락을 받는다.', [
      text('invited', '초대 안내', 120, '팀 문서에 편집자로 초대받았습니다.'),
      library('accept', 184, 44, 'wa-button', '초대 수락'),
    ]),
    annotation('inviteann1', 'invitescr1', 'accept', '초대 수락', '수락하면 스페이스 홈으로 이동한다.'),
  ];
}
