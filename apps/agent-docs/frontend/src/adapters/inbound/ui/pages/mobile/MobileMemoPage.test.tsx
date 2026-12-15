// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { MemoryRouter } from 'react-router';
import { fakeServicesOf } from '../../../../../config/fakeServices';
import { seededStore } from '../../../../outbound/memory/shared/seed';
import type { MemoCommand } from '../../../../../domain/navigation/navigation';
import { MobileMemoPage } from './MobileMemoPage';

afterEach(cleanup);
async function show() {
  const services = fakeServicesOf(seededStore(), 'Asia/Seoul');
  const initial = await services.spaces.list();
  const space = initial[0];
  if (!space) throw new Error('Missing fixture');
  let latest = initial;
  let lost: MemoCommand | undefined;
  const navigation = {
    ...services.navigation,
    preferences: () => ({ space: space.slug, timeZone: 'Asia/Seoul', diaryPattern: '일기/{YYYY-MM-DD}' }),
    writeMemo: (command: MemoCommand) => {
      if (!lost) {
        lost = command;
        return Promise.reject(new Error('응답 유실'));
      }
      return JSON.stringify(command) === JSON.stringify(lost)
        ? Promise.resolve('created')
        : Promise.reject(new Error('다른 요청'));
    },
  };
  render(
    <MemoryRouter>
      <MobileMemoPage
        userId="a"
        navigation={navigation}
        spaces={initial}
        refreshSpaces={() => Promise.resolve(latest)}
      />
    </MemoryRouter>,
  );
  const memo = screen.getByLabelText<HTMLTextAreaElement>('메모');
  fireEvent.change(memo, { target: { value: '작성한 내용' } });
  return {
    memo,
    revoke: (empty: boolean) => {
      latest = empty ? [] : initial.slice(1);
    },
    restore: () => {
      latest = initial;
    },
  };
}

it.each([true, false])('retains an uncertain write when its space disappears, empty=%s', async (empty) => {
  const view = await show();
  fireEvent.click(screen.getByRole('button', { name: '저장' }));
  const retry = await screen.findByRole<HTMLButtonElement>('button', { name: '같은 요청 다시 저장' });
  view.revoke(empty);
  fireEvent.click(retry);
  await screen.findByText(/중복 저장을 막기/);
  expect(retry.disabled).toBe(true);
  expect(view.memo.value).toBe('작성한 내용');
  expect(screen.getByLabelText<HTMLSelectElement>('스페이스').disabled).toBe(true);
  view.restore();
  fireEvent.click(screen.getByText('편집 권한 다시 확인'));
  await screen.findByText(/같은 작업 ID/);
  fireEvent.click(retry);
  expect(await screen.findByText('저장한 문서 열기')).toBeTruthy();
});

it('clears a previous space on demotion before sending without losing diary input', async () => {
  const view = await show();
  fireEvent.change(screen.getByLabelText('작성 모드'), { target: { value: 'diary' } });
  view.revoke(true);
  fireEvent.click(screen.getByRole('button', { name: '저장' }));
  await screen.findByText(/편집 권한을 다시 확인하세요/);
  expect(screen.getByLabelText<HTMLSelectElement>('스페이스').value).toBe('');
  expect(screen.getByRole<HTMLButtonElement>('button', { name: '저장' }).disabled).toBe(true);
  expect(view.memo.value).toBe('작성한 내용');
  expect(view.memo.disabled).toBe(false);
});
