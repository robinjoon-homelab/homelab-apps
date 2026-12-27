// @vitest-environment jsdom
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { fakeAnswer } from '../../../../fake/fakeServer';
import { fillBrowserGaps, mockButton } from '../../../../test-support/browser';
import { createHttpBackend } from '../../../outbound/http/httpBackend';
import { App } from '../app/App';

fillBrowserGaps();

async function open(address: string): Promise<void> {
  window.history.replaceState(null, '', address);
  render(<App backend={createHttpBackend((path, init) => Promise.resolve(fakeAnswer(path, init)))} />);
  await screen.findByRole('region', { name: '흐름 그래프' });
}

const graph = () => screen.getByRole('region', { name: '흐름 그래프' });
const cards = () =>
  [...graph().querySelectorAll<HTMLElement>('.graph-node')].map((card) => card.dataset.node ?? '');
const card = (id: string) => {
  const found = graph().querySelector<HTMLElement>(`[data-node="${id}"]`);
  if (found === null) throw new Error(`${id} 카드가 없다`);
  return within(found);
};
const selected = () => graph().querySelector<HTMLElement>('.graph-node[data-selected]')?.dataset.node;
const choose = (name: string) => fireEvent.click(within(graph()).getByRole('button', { name }));
const search = () => new URLSearchParams(window.location.search);
const seen = () => graph().querySelector('.graph-seen')?.textContent;

/** 칸에 글자를 적고 Enter로 고른다. */
function pick(label: string, text: string, ...before: readonly string[]): void {
  const input = within(graph()).getByRole('combobox', { name: label });
  fireEvent.change(input, { target: { value: text } });
  for (const key of [...before, 'Enter']) fireEvent.keyDown(input, { key });
}

describe('상태 접기', () => {
  it('처음에는 접힌 채로 열고 몇 개를 보는지 알리며, 카드마다 펼치고 접는다', async () => {
    await open('/flows/shop?node=home');
    expect(cards()).toHaveLength(21);
    expect(seen()).toBe('99개 가운데 21개 보는 중모두 보기');
    choose('홈의 상태 8개 펼치기');
    await waitFor(() => expect(cards()).toHaveLength(29));
    expect(search().getAll('open')).toEqual(['home']);
    choose('홈의 상태 8개 접기');
    await waitFor(() => expect(cards()).toHaveLength(21));
    expect(window.location.search).toBe('?node=home');
  });

  it('모두 보기를 누르면 빠짐없이 보이고 더는 걸러졌다고 하지 않는다', async () => {
    await open('/flows/shop?node=home&near=out&moves=pressed');
    choose('모두 보기');
    await waitFor(() => expect(cards()).toHaveLength(99));
    expect(seen()).toBe('');
    // 누른 버튼이 사라져도 초점은 필터 줄에 남는다.
    expect(document.activeElement).not.toBe(document.body);
    choose('상태 모두 접기');
    await waitFor(() => expect(cards()).toHaveLength(21));
  });

  it('접힌 상태의 지적과 댓글을 주인 화면에 합쳐 알린다', async () => {
    await open('/flows/shop?node=home');
    expect(card('cart').getByTitle('해결하지 않은 댓글 1개')).toBeTruthy();
    fireEvent.click(card('cart').getByRole('button', { name: /^장바구니의 지적 1개 이유 보기/ }));
    expect(within(graph()).getByText('장바구니: 불러오기 실패')).toBeTruthy();
  });

  it('합친 이동은 카드의 줄이나 선을 누르면 이름을 모두 보이고, 고르면 그 자리로 간다', async () => {
    await open('/flows/shop?node=home');
    const row = card('home').getByRole('button', { name: '이동 6개, 찾기, 이름 모두 보기, 도착: 찾기' });
    fireEvent.click(row);
    expect(within(graph()).getByRole('heading', { name: '홈 → 찾기: 이동 6개' })).toBeTruthy();
    fireEvent.click(within(graph()).getByRole('button', { name: '닫기' }));

    const line = graph().querySelector('.edge-count[data-edge="cart checkout"]');
    if (line === null) throw new Error('선이 없다');
    fireEvent.pointerDown(line, { button: 0, pointerId: 1, clientX: 5, clientY: 5 });
    fireEvent.pointerUp(line, { pointerId: 1, clientX: 5, clientY: 5 });
    expect(within(graph()).getByRole('heading', { name: '장바구니 → 주문서: 이동 4개' })).toBeTruthy();
    const [first] = within(graph()).getAllByRole('button', { name: '주문서' });
    if (first === undefined) throw new Error('갈 곳이 없다');
    fireEvent.click(first);
    await waitFor(() => expect(selected()).toBe('checkout'));
    expect(within(graph()).queryByRole('heading', { name: /이동 4개/ })).toBeNull();
  });

  it('선 위에서 끌면 옮기기만 하고 이름을 펼치지 않는다', async () => {
    await open('/flows/shop?node=home');
    const line = graph().querySelector('.edge-count');
    if (line === null) throw new Error('선이 없다');
    fireEvent.pointerDown(line, { button: 0, pointerId: 1, clientX: 5, clientY: 5 });
    fireEvent.pointerMove(line, { pointerId: 1, clientX: 60, clientY: 5 });
    fireEvent.pointerUp(line, { pointerId: 1, clientX: 60, clientY: 5 });
    expect(graph().querySelector('.graph-moves')).toBeNull();
  });
});

describe('고른 화면 주변만 보기', () => {
  it('시안을 눌러 따라가면 그래프도 그 화면의 주변으로 바뀌고, 뒤로 가면 돌아온다', async () => {
    await open('/flows/shop?node=home');
    choose('고른 화면 주변만');
    await waitFor(() => expect(search().get('near')).toBe('out'));
    // 고른 화면이 맨 앞에 오고, 이어진 것이 다음 열에 선다.
    expect(cards()[0]).toBe('home');
    expect(cards().toSorted()).toEqual([
      'account',
      'cart',
      'end',
      'home',
      'notices',
      'product',
      'products',
      'search',
    ]);
    fireEvent.click(mockButton('장바구니'));
    await waitFor(() => expect(selected()).toBe('cart'));
    expect(cards().toSorted()).toEqual(['cart', 'checkout', 'home', 'product', 'remove']);
    fireEvent.click(screen.getByRole('button', { name: '뒤로' }));
    await waitFor(() => expect(cards()).toHaveLength(8));
  });

  it('방향과 단계를 고르면 주소에 남는다', async () => {
    await open('/flows/shop?node=cart&near=out');
    const pickOption = (name: string, value: string) =>
      fireEvent.change(within(graph()).getByRole('combobox', { name }), { target: { value } });
    pickOption('주변의 방향', 'in');
    await waitFor(() => expect(cards()).toContain('removing'));
    pickOption('주변의 단계', 'all');
    await waitFor(() => expect(cards()).toContain('start'));
    expect(window.location.search).toBe('?node=cart&near=in&reach=all');
  });

  it('지적의 링크로 가려진 노드에 가면 그 주변을 보이고, 지적의 수는 그대로다', async () => {
    await open('/flows/shop?node=address&near=out');
    expect(cards()).not.toContain('cart');
    const [summary] = screen.getAllByText('지적 1');
    if (summary === undefined) throw new Error('지적이 없다');
    fireEvent.click(summary);
    fireEvent.click(screen.getByRole('button', { name: '장바구니: 불러오기 실패' }));
    await waitFor(() => expect(selected()).toBe('cart-failed'));
    expect(cards()).toContain('cart');
    expect(screen.getAllByText('지적 1')).toHaveLength(1);
  });
});

describe('이름으로 찾기', () => {
  it('키보드만으로 접혀 있는 상태까지 찾아 고른다', async () => {
    await open('/flows/shop?node=home');
    pick('이름으로 찾기', '배송지', 'ArrowDown', 'ArrowDown');
    await waitFor(() => expect(selected()).toBe('address-submitting'));
    expect(within(graph()).queryByRole('listbox')).toBeNull();
  });

  it('한글을 조합하는 동안의 Enter로는 고르지 않고, 맞는 이름이 없으면 없다고 한다', async () => {
    await open('/flows/shop?node=home');
    const input = within(graph()).getByRole('combobox', { name: '이름으로 찾기' });
    fireEvent.change(input, { target: { value: '장바구' } });
    fireEvent.keyDown(input, { key: 'Enter', isComposing: true });
    expect(within(graph()).getByRole('listbox')).toBeTruthy();
    expect(selected()).toBe('home');
    fireEvent.change(input, { target: { value: '없는 화면' } });
    expect(within(graph()).getByText('그런 이름이 없습니다.')).toBeTruthy();
    fireEvent.keyDown(input, { key: 'Escape' });
    expect(within(graph()).queryByRole('listbox')).toBeNull();
  });
});

describe('사람이 누르는 이동만 보기', () => {
  it('이어지지 않는 노드를 숨기고 가린 이동의 수를 카드에 적는다', async () => {
    await open('/flows/shop?node=home');
    choose('사람이 누르는 이동만');
    await waitFor(() => expect(cards()).not.toContain('paying'));
    expect(cards()).toContain('start');
    fireEvent.click(card('checkout').getByRole('button', { name: /가려진 이동 1개 보기/ }));
    expect(within(graph()).getByText(/주문서: 보내는 중에서/)).toBeTruthy();
  });

  it('노드를 모두 보고 있어도 가린 이동이 있으면 알린다', async () => {
    await open('/flows/big?node=many&moves=pressed');
    expect(cards()).toHaveLength(4);
    expect(seen()).toBe('4개 가운데 4개 보는 중 · 이동 1개 가림모두 보기');
  });
});

describe('길 찾기', () => {
  const steps = () =>
    within(within(graph()).getByRole('list', { name: '길의 순서' }))
      .getAllByRole('listitem')
      .map((item) => item.textContent);

  it('지금 고른 화면에서 도착까지 무엇을 누를지 차례대로 보이고, 누르면 그 자리로 간다', async () => {
    await open('/flows/shop?node=home');
    choose('길 찾기');
    pick('도착', '결제 회사');
    await waitFor(() => expect(cards()).toHaveLength(5));
    expect(steps()).toEqual([
      '홈 ‘상품 고르기’ 누르기',
      '상품 ‘바로 사기’ 누르기',
      '주문서 ‘보내기’ 누르기',
      '주문서: 보내는 중 시스템: 보냄 (성공)',
      '결제 회사도착',
    ]);
    fireEvent.click(within(graph()).getByRole('button', { name: '주문서' }));
    await waitFor(() => expect(selected()).toBe('checkout'));
    expect(cards()).toHaveLength(5);
  });

  it('고른 자리가 길에 없으면 길의 출발로 옮기고, 길 밖으로 가면 길을 거둔다', async () => {
    await open('/flows/shop?node=home');
    choose('길 찾기');
    pick('출발', '알림');
    pick('도착', '주문 내역');
    await waitFor(() => expect(selected()).toBe('notices'));
    expect(cards()).toEqual(['notices', 'orders']);
    fireEvent.click(mockButton('홈'));
    await waitFor(() => expect(selected()).toBe('home'));
    expect(search().has('from')).toBe(false);
    expect(cards()).toHaveLength(21);
  });

  it('누르는 이동만으로 길이 없으면 모든 이동으로 찾는 길을 알려 준다', async () => {
    await open('/flows/shop?node=home&moves=pressed&from=start&to=orders');
    expect(within(graph()).getByText(/사람이 누르는 이동만으로는 갈 수 없습니다/)).toBeTruthy();
    choose('모든 이동으로 찾기');
    await waitFor(() => expect(steps()).toHaveLength(6));
  });

  it('어느 쪽으로도 갈 수 없으면 없다고 하고 그래프는 그대로 둔다', async () => {
    await open('/flows/shop?node=home&from=end&to=home');
    expect(within(graph()).getByText('출발에서 도착까지 이어지는 길이 없습니다.')).toBeTruthy();
    expect(cards()).toHaveLength(21);
  });
});
