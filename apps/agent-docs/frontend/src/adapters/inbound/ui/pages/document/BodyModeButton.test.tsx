// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, expect, it } from 'vitest';
import { setThemePreference } from '../../hooks/useTheme';
import { BodyModeButton } from './BodyModeButton';

afterEach(cleanup);

function Toggle({ disabled }: { disabled: boolean }) {
  const [reading, setReading] = useState(false);
  return (
    <BodyModeButton disabled={disabled} onClick={() => setReading(true)}>
      {reading ? '본문 편집' : '편집 마치기'}
    </BodyModeButton>
  );
}

it('공통 버튼은 비활성일 때 전환을 막고 활성화하면 같은 버튼에서 레이블을 갱신한다', async () => {
  // jsdom supports constructible stylesheets but lacks adoption and form validation.
  Object.assign(Document.prototype, { adoptedStyleSheets: [] });
  Object.assign(ElementInternals.prototype, { validity: { valid: true }, setValidity() {} });
  await import('../../../../../config/productDesignSystem');
  setThemePreference('light');
  const view = render(<Toggle disabled />);
  const button = screen.getByText('편집 마치기');
  expect(button.localName).toBe('wa-button');
  expect(button.closest('.hl-theme')?.getAttribute('data-theme')).toBe('light');
  await waitFor(() => expect(button.shadowRoot?.querySelector('button')?.disabled).toBe(true));
  expect(button.getAttribute('variant')).toBe('brand');
  expect(button.getAttribute('appearance')).toBe('plain');
  expect(button.getAttribute('size')).toBe('s');
  fireEvent.click(button);
  expect(screen.queryByText('본문 편집')).toBeNull();
  view.rerender(<Toggle disabled={false} />);
  await waitFor(() => expect(button.shadowRoot?.querySelector('button')?.disabled).toBe(false));
  button.focus();
  expect(document.activeElement).toBe(button);
  act(() => setThemePreference('dark'));
  expect(button.closest('.hl-theme')?.getAttribute('data-theme')).toBe('dark');
  act(() => button.click());
  expect(screen.getByText('본문 편집')).toBe(button);
});
