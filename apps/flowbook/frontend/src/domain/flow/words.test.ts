import { describe, expect, it } from 'vitest';
import { memoFlow } from '../../test-support/flows';
import { acceptedNames, describePlace, explain, ruleName } from './words';

describe('규칙 이름', () => {
  it('규칙과 값을 사람이 읽을 말로 바꾼다', () => {
    const say = (rule: string, ...values: string[]) => explain({ rule, at: [], values }, memoFlow);
    expect(say('ROLE_MISSING', 'LIST', 'CHART')).toBe('디자인 시스템에 필요한 부품이 없습니다: 목록, 차트');
    expect(say('EXEMPTION_RATIO_EXCEEDED', '2', '11')).toContain('11개 가운데 2개');
    expect(ruleName('EMPTY_STATE_MISSING', memoFlow)).toBe('비어 있음 상태가 없습니다');
  });

  it('모르는 규칙은 원래 이름을 보여 준다', () => {
    expect(explain({ rule: 'BRAND_NEW', at: [], values: ['3'] }, memoFlow)).toBe(
      '지키지 않은 규칙: BRAND_NEW 3',
    );
  });

  it('위치를 노드, 이동, 요소의 이름으로 적는다', () => {
    const place = (...at: string[]) => describePlace({ rule: 'UNREACHABLE', at, values: [] }, memoFlow);
    expect(place()).toBe('흐름 전체');
    expect(place('list')).toBe('list');
    expect(place('list', 'write')).toBe('list › write');
    expect(place('list', 'chart')).toBe('list › 요소 chart');
  });

  it('역할을 모두 받는 자리는 줄여 적는다', () => {
    const roles =
      'ACTION LINK INPUT CHOICE NAVIGATION HEADING BODY MEDIA LIST TABLE FORM DIALOG ALERT CHART GROUP LAYOUT';
    expect(acceptedNames(roles.split(' '))).toBe('모든 부품');
    expect(acceptedNames(['LIST', 'CHART'])).toBe('목록, 차트');
  });
});
