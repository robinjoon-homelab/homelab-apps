// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { fakeServicesOf } from '../../../../config/fakeServices';
import { ServicesProvider } from '../../../../config/ServicesContext';
import { seededStore } from '../../../outbound/memory/shared/seed';
import { App } from './App';

afterEach(() => {
  cleanup();
  window.history.replaceState(null, '', '/');
});

it('기존 바로가기로 들어오면 주소를 홈으로 교체하고 사이드바에서 이전 링크를 제공하지 않는다', async () => {
  window.history.replaceState(null, '', '/m?new=space');
  const length = window.history.length;
  render(
    <ServicesProvider services={fakeServicesOf(seededStore())}>
      <App />
    </ServicesProvider>,
  );

  await screen.findByRole('heading', { level: 1, name: '홈' });
  expect(window.location.pathname).toBe('/');
  expect(window.location.search).toBe('');
  expect(window.history.length).toBe(length);
  expect(document.querySelector('a[href="/m"]')).toBeNull();
});
