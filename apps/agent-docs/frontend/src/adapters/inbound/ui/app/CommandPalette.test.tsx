// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { MemoryRouter, useLocation } from 'react-router';
import { ServicesProvider } from '../../../../config/ServicesContext';
import { fakeServicesOf } from '../../../../config/fakeServices';
import { seededStore } from '../../../outbound/memory/shared/seed';
import { CommandPalette } from './CommandPalette';

if (typeof HTMLDialogElement.prototype.showModal !== 'function') {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.open = true;
  };
}
afterEach(cleanup);
function Location() {
  const location = useLocation();
  return <output>{location.pathname + location.search}</output>;
}

it.each(['/s/team/d/doc-1', '/', '/settings/data'])(
  'opens global search from %s without carrying space filters',
  async (path) => {
    const services = fakeServicesOf(seededStore(), 'Asia/Seoul');
    render(
      <MemoryRouter initialEntries={[path + '?space=team']}>
        <ServicesProvider services={services}>
          <CommandPalette open onClose={() => {}} />
          <Location />
        </ServicesProvider>
      </MemoryRouter>,
    );
    const field = screen.getByRole('combobox');
    fireEvent.change(field, { target: { value: 'cross space' } });
    if (path === '/') fireEvent.click(screen.getByText('전체 검색'));
    else fireEvent.keyDown(field, { key: 'Enter' });
    expect(await screen.findByText('/search?q=cross+space')).toBeTruthy();
  },
);
