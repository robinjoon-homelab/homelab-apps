import { describe, expect, it } from 'vitest';
import { connectionStatus } from './connection';
import { relativeTime } from './time';

const now = new Date(2026, 11, 27, 12).getTime();
const before = (minutes: number) => new Date(now - minutes * 60_000).toISOString();

describe('시간 읽기', () => {
  it.each([
    [0.5, '방금'],
    [5, '5분 전'],
    [60 * 3, '3시간 전'],
    [60 * 24 * 2, '2일 전'],
    [60 * 24 * 10, '12월 17일'],
    [60 * 24 * 400, '2025년 11월 22일'],
    [-60 * 24 * 5, '2027년 1월 1일'],
  ])('%i분 전은 %s', (minutes, expected) => {
    expect(relativeTime(before(minutes), now)).toBe(expected);
  });

  it('읽을 수 없는 시간은 원문을 보여 준다', () => {
    expect(relativeTime('언젠가', now)).toBe('언젠가');
  });
});

describe('연결 상태', () => {
  const connection = {
    id: 'k',
    clientName: 'c',
    permission: 'read',
    createdAt: before(10),
    expiresAt: before(-10),
  };

  it('회수한 연결은 만료 전이어도 끝난 것이다', () => {
    expect(connectionStatus(connection, now)).toBe('ACTIVE');
    expect(connectionStatus({ ...connection, expiresAt: before(0) }, now)).toBe('EXPIRED');
    expect(connectionStatus({ ...connection, revokedAt: before(1) }, now)).toBe('REVOKED');
  });
});
