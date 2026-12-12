import { useLayoutEffect, useRef, useState, type ReactNode } from 'react';

// Keep the contents mounted while closed so an unfinished reply survives dismissal.
export function Drawer({
  open,
  label,
  className,
  children,
  onClose,
}: {
  open: boolean;
  label: string;
  className: string;
  children: ReactNode;
  onClose: () => void;
}) {
  const [visited, setVisited] = useState(open);
  if (open && !visited) setVisited(true);
  const ref = useRef<HTMLDialogElement>(null);
  useLayoutEffect(() => {
    const drawer = ref.current;
    if (!drawer || !open) return;
    const trigger = document.activeElement;
    drawer.showModal();
    const destination =
      drawer.querySelector<HTMLElement>('[data-drawer-focus]') ??
      drawer.querySelector<HTMLElement>('[data-drawer-close]');
    destination?.focus();
    return () => {
      drawer.close();
      if (
        trigger instanceof HTMLElement &&
        trigger.isConnected &&
        (document.activeElement === document.body || drawer.contains(document.activeElement))
      )
        trigger.focus({ preventScroll: true });
    };
  }, [open]);
  return (
    <dialog
      ref={ref}
      className={`drawer ${className}`}
      aria-label={label}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onKeyDown={(event) => {
        if (event.key !== 'Escape' || event.defaultPrevented || event.nativeEvent.isComposing) return;
        event.preventDefault();
        event.stopPropagation();
        onClose();
      }}
      onClick={(event) => {
        if (event.target !== event.currentTarget) return;
        const rect = event.currentTarget.getBoundingClientRect();
        if (event.clientX < rect.left || event.clientX > rect.right) onClose();
      }}
    >
      {visited ? children : null}
    </dialog>
  );
}
