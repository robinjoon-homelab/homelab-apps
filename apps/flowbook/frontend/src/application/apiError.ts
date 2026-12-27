export type ApiErrorKind =
  /** 로그인이 끝났다. */
  | 'signedOut'
  /** 없거나 볼 수 없다. 서버는 둘을 구별해 주지 않는다. */
  | 'notFound'
  /** 보안 토큰이 낡았다. 화면을 새로 고치면 풀린다. */
  | 'forbidden'
  /** 보낸 내용을 서버가 받지 않았다. */
  | 'refused'
  /** 서버에 닿지 못했거나 서버가 답하지 못했다. */
  | 'unavailable'
  /** 답이 계약과 다르다. */
  | 'unreadable';

export class ApiError extends Error {
  constructor(
    readonly kind: ApiErrorKind,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

export function errorKind(error: unknown): ApiErrorKind {
  return error instanceof ApiError ? error.kind : 'unavailable';
}
