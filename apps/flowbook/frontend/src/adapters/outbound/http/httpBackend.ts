import type { ApiErrorKind } from '../../../application/apiError';
import { ApiError, errorKind } from '../../../application/apiError';
import type { Backend, Fetched, Unchanged } from '../../../application/backend';
import { UNCHANGED } from '../../../application/backend';
import { readFlow, readVersions } from './readFlow';
import {
  readConnections,
  readKit,
  readPlacedThreads,
  readSpace,
  readSpaces,
  readThread,
  readThreads,
} from './readOthers';
import { Reader } from './json';

export type Fetch = (path: string, init: RequestInit) => Promise<Response>;

export function createHttpBackend(fetch: Fetch): Backend {
  const http = new Http(fetch);
  const thread = async (method: string, path: string, body?: object) =>
    readThread(await http.send(method, path, body));
  return {
    me: () => http.me(),
    spaces: async () => readSpaces(await http.get('/api/spaces')),
    space: async (slug) => readSpace(await http.get(`/api/spaces/${id(slug)}`)),
    kit: async (slug, version) => readKit(await http.get(`/api/spaces/${id(slug)}/kit${query({ version })}`)),
    flow: (flow, { version, etag } = {}) =>
      http.getTagged(`/api/flows/${id(flow)}${query({ version })}`, etag, readFlow),
    versions: async (flow) => readVersions(await http.get(`/api/flows/${id(flow)}/versions`)),
    threads: (flow, etag) => http.getTagged(`/api/flows/${id(flow)}/threads`, etag, readThreads),
    answeredThreads: async () => readPlacedThreads(await http.get('/api/threads?status=ANSWERED')),
    openThread: (flow, opened) => thread('POST', `/api/flows/${id(flow)}/threads`, opened),
    reply: (target, body) => thread('POST', `/api/threads/${id(target)}/comments`, { body }),
    resolve: (target) => thread('POST', `/api/threads/${id(target)}/resolve`),
    reopen: (target) => thread('POST', `/api/threads/${id(target)}/reopen`),
    editComment: (comment, body) => thread('PATCH', `/api/comments/${id(comment)}`, { body }),
    deleteComment: (comment) => thread('DELETE', `/api/comments/${id(comment)}`),
    connections: async () => readConnections(await http.get('/api/connections')),
    revokeConnection: async (connection) => {
      await http.send('DELETE', `/api/connections/${id(connection)}`);
    },
    assetUrl: (asset) => `/api/assets/${id(asset)}/content`,
  };
}

const id = encodeURIComponent;

function query(values: Readonly<Record<string, string | number | undefined>>): string {
  const given = Object.entries(values).flatMap(([name, value]) =>
    value === undefined ? [] : [[name, String(value)]],
  );
  return given.length === 0 ? '' : `?${new URLSearchParams(given).toString()}`;
}

class Http {
  /** 로그인에 묶인 값이라 다시 로그인하면 바뀐다. */
  private csrfToken: string | undefined;

  constructor(private readonly fetch: Fetch) {}

  async me(): Promise<{ readonly login: string }> {
    const me = Reader.of(await this.get('/api/me'), 'me');
    this.csrfToken = me.text('csrfToken');
    return { login: me.text('login') };
  }

  async get(path: string): Promise<unknown> {
    return bodyOf(await this.request(path, { method: 'GET' }));
  }

  /** 표식을 직접 보내면 브라우저 캐시를 거치지 않아 304가 그대로 온다. */
  async getTagged<T>(
    path: string,
    known: string | undefined,
    read: (value: unknown) => T,
  ): Promise<Fetched<T> | Unchanged> {
    const headers = known === undefined ? undefined : { 'If-None-Match': known };
    const response = await this.request(path, { method: 'GET', headers });
    if (response.status === 304) return UNCHANGED;
    return { value: read(await bodyOf(response)), etag: response.headers.get('ETag') ?? undefined };
  }

  /** 다른 탭에서 다시 로그인했으면 가진 토큰이 낡았다. 서버가 처리하기 전에 거절하므로 새로 읽어 한 번만 다시 보낸다. */
  async send(method: string, path: string, body?: object): Promise<unknown> {
    const known = this.csrfToken;
    if (known !== undefined) {
      try {
        return await this.sendWith(known, method, path, body);
      } catch (error) {
        if (errorKind(error) !== 'forbidden') throw error;
      }
    }
    await this.me();
    return this.sendWith(this.csrfToken ?? '', method, path, body);
  }

  private async sendWith(token: string, method: string, path: string, body?: object): Promise<unknown> {
    const headers = new Headers({ 'X-CSRF-TOKEN': token });
    if (body !== undefined) headers.set('Content-Type', 'application/json');
    return bodyOf(await this.request(path, { method, headers, body: body && JSON.stringify(body) }));
  }

  private async request(path: string, init: RequestInit): Promise<Response> {
    const headers = new Headers(init.headers);
    headers.set('Accept', 'application/json');
    let response: Response;
    try {
      response = await this.fetch(path, { ...init, headers, credentials: 'same-origin' });
    } catch {
      throw new ApiError('unavailable', '서버에 연결하지 못했습니다.');
    }
    if (response.ok || response.status === 304) return response;
    throw new ApiError(kindOf(response.status), await detailOf(response));
  }
}

function kindOf(status: number): ApiErrorKind {
  if (status === 401) return 'signedOut';
  if (status === 403) return 'forbidden';
  if (status === 404) return 'notFound';
  return status >= 500 ? 'unavailable' : 'refused';
}

async function detailOf(response: Response): Promise<string> {
  try {
    const { detail } = (await response.json()) as { detail?: unknown };
    if (typeof detail === 'string') return detail;
  } catch {
    // 프록시가 준 오류는 JSON이 아닐 수 있다.
  }
  return `HTTP ${response.status}`;
}

async function bodyOf(response: Response): Promise<unknown> {
  if (response.status === 204) return undefined;
  try {
    return await response.json();
  } catch {
    throw new ApiError('unreadable', '서버의 답을 읽지 못했습니다.');
  }
}
