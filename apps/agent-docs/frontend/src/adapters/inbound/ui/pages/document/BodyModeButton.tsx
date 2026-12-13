import { createElement } from 'react';
import { useTheme } from '../../hooks/useTheme';

export function BodyModeButton({
  disabled,
  onClick,
  children,
}: {
  disabled: boolean;
  onClick: () => void;
  children: string;
}) {
  const theme = useTheme();
  const props = { type: 'button' as const, disabled, onClick: disabled ? undefined : onClick };
  if (
    typeof ElementInternals === 'undefined' ||
    !('setValidity' in ElementInternals.prototype) ||
    !customElements.get('wa-button')
  ) {
    return (
      <button {...props} className="btn btn-ghost btn-small body-mode">
        {children}
      </button>
    );
  }
  return (
    <span className="hl-theme body-mode" data-theme={theme}>
      {createElement('wa-button', { ...props, variant: 'brand', size: 's', appearance: 'plain' }, children)}
    </span>
  );
}
