// @vitest-environment jsdom
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { fakeAnswer } from '../../../../fake/fakeServer';
import {
  drawnMarks,
  drawnParts,
  fillBrowserGaps,
  mockButton,
  mockText,
} from '../../../../test-support/browser';
import type { Fetch } from '../../../outbound/http/httpBackend';
import { createHttpBackend } from '../../../outbound/http/httpBackend';
import { App } from '../app/App';
import { POLL_INTERVAL } from '../common/useResource';

fillBrowserGaps();

const fake: Fetch = (path, init) => Promise.resolve(fakeAnswer(path, init));

async function open(address: string, fetch: Fetch = fake): Promise<void> {
  window.history.replaceState(null, '', address);
  render(<App backend={createHttpBackend(fetch)} />);
  await screen.findByRole('region', { name: '화면' });
}

const layers = () =>
  [...document.querySelectorAll<HTMLElement>('.device-layer')].map(
    (layer) => `${layer.dataset.opening}${layer.hasAttribute('inert') ? ' 뒤' : ''}`,
  );
const trail = () =>
  within(screen.getByRole('list', { name: '지나온 길' }))
    .getAllByRole('listitem')
    .map((item) => item.textContent);
const address = () => window.location.search;

describe('시안 따라가기', () => {
  it('시안의 버튼을 누르면 이어진 화면으로 가고 뒤로 돌아온다', async () => {
    await open('/flows/notes');
    expect(mockText()).toContain('장보기');
    fireEvent.click(mockButton('새 메모'));
    await waitFor(() => expect(mockText()).toContain('제목'));
    expect(address()).toBe('?node=editor');
    fireEvent.click(screen.getByRole('button', { name: '뒤로' }));
    await waitFor(() => expect(mockText()).toContain('장보기'));
    expect(trail()).toEqual(['메모 목록']);
  });

  it('처리에 닿으면 갈래를 고르게 하고 고른 결과를 보여 준다', async () => {
    await open('/flows/notes?node=editor-saving');
    const automatic = screen.getByRole('group', { name: '화면에서 누를 수 없는 이동' });
    fireEvent.click(within(automatic).getByRole('button', { name: /저장 요청을 보냄/ }));
    const branches = await screen.findByRole('group', { name: '메모 저장의 갈래' });
    expect(within(branches).getAllByRole('button')).toHaveLength(3);
    fireEvent.click(within(branches).getByRole('button', { name: /제목이 비어 있음/ }));
    await waitFor(() => expect(mockText()).toContain('제목을 적어 주세요'));
    expect(trail()).toEqual(['저장하는 중', '메모 저장', '제목이 빠짐']);
  });

  it('팝업은 이전 화면 위에 띄우고 닫으면 이전 화면을 다시 쓸 수 있다', async () => {
    await open('/flows/notes');
    fireEvent.click(mockButton('삭제'));
    await waitFor(() => expect(layers()).toEqual(['PAGE 뒤', 'POPUP']));
    fireEvent.click(mockButton('취소'));
    await waitFor(() => expect(layers()).toEqual(['PAGE']));
  });

  it('처리 중인 버튼은 눌러도 움직이지 않는다', async () => {
    await open('/flows/notes?node=editor-saving');
    fireEvent.click(mockButton('저장하는 중'));
    expect(address()).toBe('?node=editor-saving');
  });
});

describe('링크로 열기', () => {
  it('노드와 요소가 든 주소를 열면 같은 자리를 보여 준다', async () => {
    await open('/flows/notes?node=delete-confirm&el=confirm');
    expect(layers()).toEqual(['PAGE 뒤', 'POPUP']);
    expect(drawnMarks()).toEqual(['confirm picked']);
    expect(screen.getByText('고른 요소')).toBeTruthy();
  });

  it('예전 버전은 읽기 전용이라고 알리고 새 댓글을 받지 않는다', async () => {
    await open('/flows/notes?version=11&node=notes');
    expect(screen.getByText('예전 버전 11입니다. 읽기 전용입니다.')).toBeTruthy();
    expect(screen.getByRole('heading', { name: '메모 (예전 이름)', level: 2 })).toBeTruthy();
    expect(document.querySelector('textarea')).toBeNull();
  });

  it('이 버전에 없는 노드를 가리키면 알리고 첫 화면을 연다', async () => {
    await open('/flows/notes?node=archive');
    expect(screen.getByText(/노드\(archive\)가 이 버전에 없어/)).toBeTruthy();
    expect(mockText()).toContain('장보기');
  });

  it('노드는 있지만 요소가 없으면 그 요소가 없다고 알린다', async () => {
    await open('/flows/notes?node=notes&el=old-button');
    expect(screen.getByText(/요소\(old-button\)가 이 버전의 화면에 없습니다/)).toBeTruthy();
  });
});

describe('설명', () => {
  it('빈틈의 이유와 건너뛴 이유를 보여 준다', async () => {
    await open('/flows/share?node=people');
    const about = screen.getByRole('complementary', { name: '설명과 댓글' });
    expect(within(about).getByText('비어 있음 상태가 없습니다.')).toBeTruthy();
    expect(within(about).getByText(/연락처는 기기에 이미 있어서/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /^주소로 초대의 지적 1개 이유 보기/ }));
    expect(screen.getAllByText(/도착할 노드가 그래프에 없습니다: invite-form/).length).toBeGreaterThan(2);
  });

  it('직접 그린 것의 비율과 이유를 보이고 화면에 표시한다', async () => {
    await open('/flows/stats');
    expect(screen.getByText('부품 11, 직접 그린 것 1, 이미지 0')).toBeTruthy();
    expect(
      within(screen.getByRole('complementary')).getByText(/차트 부품이 디자인 시스템에 없다/),
    ).toBeTruthy();
    fireEvent.click(screen.getByRole('checkbox', { name: '직접 그린 요소를 화면에 표시' }));
    // 같은 요소에 댓글 표시가 있어도 가려지지 않는다.
    expect(drawnMarks()).toEqual(['trend exception', 'trend commented']);
  });
});

describe('댓글', () => {
  const panel = () => screen.getByRole('complementary', { name: '설명과 댓글' });
  const written = () => within(panel()).findByText('조금 더 크게 해 주세요', { selector: 'p' });
  const target = () => {
    const select = within(panel()).getByRole<HTMLSelectElement>('combobox', { name: '대상' });
    return select.selectedOptions[0]?.textContent;
  };
  const showThreads = () => fireEvent.click(within(panel()).getByRole('button', { name: /^댓글 \d/ }));

  it('화면에서 고른 요소에 댓글을 달고 해결한 뒤 다시 연다', async () => {
    await open('/flows/notes?node=notes-empty');
    fireEvent.click(screen.getByRole('button', { name: '요소 고르기' }));
    fireEvent.click(mockButton('첫 메모 쓰기'));
    expect(address()).toBe('?node=notes-empty&el=first');
    const body = await within(panel()).findByPlaceholderText('새 댓글');
    expect(target()).toBe('요소: 메모 없음 › 버튼 ‘첫 메모 쓰기’');
    fireEvent.change(body, { target: { value: '조금 더 크게 해 주세요' } });
    fireEvent.click(within(panel()).getByRole('button', { name: '댓글 달기' }));
    const card = (await written()).closest('article') as HTMLElement;
    expect(within(card).getByRole('button', { name: '메모 없음 › 버튼 ‘첫 메모 쓰기’' })).toBeTruthy();
    expect(within(card).getByText('열림')).toBeTruthy();

    fireEvent.click(within(card).getByRole('button', { name: '해결' }));
    // 해결한 카드는 이 노드를 보는 동안 그 자리에 남는다.
    expect(await within(card).findByText('해결함')).toBeTruthy();
    fireEvent.click(await within(card).findByRole('button', { name: '다시 열기' }));
    expect(await within(card).findByText('열림')).toBeTruthy();

    fireEvent.click(await within(card).findByRole('button', { name: '해결' }));
    await within(card).findByText('해결함');
    fireEvent.click(mockButton('첫 메모 쓰기'));
    await waitFor(() => expect(within(panel()).queryByText('조금 더 크게 해 주세요')).toBeNull());
    fireEvent.click(within(panel()).getByRole('checkbox', { name: '해결한 댓글도' }));
    expect(await written()).toBeTruthy();
  });

  it('바뀌거나 지워진 자리를 알리고 그때 화면으로 가는 길을 준다', async () => {
    await open('/flows/notes');
    showThreads();
    expect(within(panel()).getByText(/댓글을 단 뒤로 이 자리가 바뀌었습니다/)).toBeTruthy();
    expect(within(panel()).getByText(/댓글을 단 자리가 지워졌습니다/)).toBeTruthy();
    const link = within(panel()).getByRole('link', { name: '그때 화면 보기 (버전 11)' });
    expect(link.getAttribute('href')).toBe('/flows/notes?version=11&node=notes&el=write');
    // 답해 고친 버전이 지금 버전이면 버전을 고정하지 않는다.
    const answer = within(panel()).getByRole('link', { name: '버전 12' });
    expect(answer.getAttribute('href')).toBe('/flows/notes?node=notes&el=write');
  });

  it('쓰던 댓글은 예전 버전을 보고 와도 남는다', async () => {
    await open('/flows/notes');
    showThreads();
    fireEvent.change(within(panel()).getByPlaceholderText('새 댓글'), { target: { value: '쓰다 만 글' } });
    fireEvent.click(within(panel()).getByRole('link', { name: '그때 화면 보기 (버전 11)' }));
    fireEvent.click(await screen.findByRole('link', { name: /지금 버전 12/ }));
    await waitFor(() => expect(screen.queryByText(/읽기 전용입니다/)).toBeNull());
    const body = await screen.findByPlaceholderText<HTMLTextAreaElement>('새 댓글');
    expect(body.value).toBe('쓰다 만 글');
  });

  it('보내지 못하면 적은 글을 남기고 이유를 알린다', async () => {
    await open('/flows/notes', (path, init) =>
      init.method === 'POST' ? Promise.resolve(new Response('{}', { status: 401 })) : fake(path, init),
    );
    showThreads();
    const body = within(panel()).getByPlaceholderText<HTMLTextAreaElement>('새 댓글');
    fireEvent.change(body, { target: { value: '사라지면 안 되는 글' } });
    fireEvent.click(within(panel()).getByRole('button', { name: '댓글 달기' }));
    expect(await within(panel()).findByText(/적은 글은 그대로 있습니다/)).toBeTruthy();
    expect(body.value).toBe('사라지면 안 되는 글');
    expect(screen.getByText(/로그인이 끝났습니다. 쓰던 댓글은/)).toBeTruthy();
  });
});

describe('새 내용 확인', () => {
  it('탭이 보이는 동안 바뀐 흐름만 새로 보여 주고, 확인하지 못하면 보던 것을 남긴다', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    try {
      let version = 12;
      let broken = false;
      await open('/flows/notes', async (path, init) => {
        if (path !== '/api/flows/notes') return fake(path, init);
        if (broken) return new Response('{}', { status: 503 });
        const etag = `"${version}"`;
        if (new Headers(init.headers).get('If-None-Match') === etag)
          return new Response(null, { status: 304 });
        const flow = (await fakeAnswer(path, {}).json()) as Record<string, unknown>;
        const title = version === 12 ? '메모' : '바뀐 제목';
        return new Response(JSON.stringify({ ...flow, version, latest: version, title }), {
          headers: { ETag: etag },
        });
      });
      const surface = drawnParts()[0];
      await act(() => vi.advanceTimersByTimeAsync(POLL_INTERVAL));
      // 바뀌지 않았으면 시안을 다시 그리지 않는다.
      expect(drawnParts()[0]).toBe(surface);
      expect(screen.queryByText(/보는 사이에/)).toBeNull();

      version = 13;
      await act(() => vi.advanceTimersByTimeAsync(POLL_INTERVAL));
      expect(await screen.findByRole('heading', { name: '바뀐 제목' })).toBeTruthy();
      expect(screen.getByText(/보는 사이에 버전 13/)).toBeTruthy();

      broken = true;
      await act(() => vi.advanceTimersByTimeAsync(POLL_INTERVAL));
      expect(await screen.findByText(/새 내용이 있는지 확인하지 못했습니다/)).toBeTruthy();
      expect(screen.getByRole('heading', { name: '바뀐 제목' })).toBeTruthy();
    } finally {
      vi.useRealTimers();
    }
  });
});
