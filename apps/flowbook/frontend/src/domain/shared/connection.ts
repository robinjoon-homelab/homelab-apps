/** 에이전트가 이 앱에 붙은 연결 하나. */
export interface Connection {
  readonly id: string;
  readonly clientName: string;
  readonly clientHost?: string;
  readonly permission: string;
  /** 없으면 모든 스페이스를 다룰 수 있다. */
  readonly spaces?: readonly string[];
  readonly createdAt: string;
  readonly lastUsedAt?: string;
  readonly expiresAt: string;
  readonly revokedAt?: string;
}

export type ConnectionStatus = 'ACTIVE' | 'EXPIRED' | 'REVOKED';

export function connectionStatus(connection: Connection, now: number): ConnectionStatus {
  if (connection.revokedAt !== undefined) return 'REVOKED';
  return Date.parse(connection.expiresAt) <= now ? 'EXPIRED' : 'ACTIVE';
}
