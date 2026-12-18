import { useSyncExternalStore } from 'react';
import { useMediaQuery } from './useMediaQuery';

export type PointerKind = 'touch' | 'mouse';

const TOUCH_FIRST = '(hover: none) and (pointer: coarse)';
const NARROW = '(max-width: 1023px)';
/** A press with no click or cancel after it, such as a long press, still settles by then. */
const PRESS_SETTLES_MS = 600;

let pressed: PointerKind | null = null;
let shown: PointerKind | null = null;
let settle: number | undefined;
const listeners = new Set<() => void>();

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function show(): void {
  if (shown === pressed) return;
  shown = pressed;
  listeners.forEach((listener) => listener());
}

/**
 * Remembers whether the last press came from a finger or a mouse. Media queries cannot say: Samsung's Chromium
 * browsers report their touchscreens as hovering fine pointers. A pen keeps the earlier answer, since a stylus may
 * sit on a tablet screen or on a desktop drawing pad.
 */
export function trackPointerInput(target: Window): () => void {
  const press = (event: PointerEvent) => {
    if (event.pointerType === 'touch' || event.pointerType === 'mouse') pressed = event.pointerType;
  };
  // Controls follow the pointer kind, so the screen catches up only once the press is over: swapping them on
  // pointerdown would remove the control under the finger or cursor before its click lands.
  const showAfter = (delay: number) => () => {
    target.clearTimeout(settle);
    settle = target.setTimeout(show, delay);
  };
  const ended = showAfter(0);
  const released = showAfter(PRESS_SETTLES_MS);
  target.addEventListener('pointerdown', press, { capture: true, passive: true });
  target.addEventListener('pointerup', released, { capture: true, passive: true });
  target.addEventListener('pointercancel', ended, { capture: true, passive: true });
  target.addEventListener('click', ended, { capture: true, passive: true });
  return () => {
    target.removeEventListener('pointerdown', press, { capture: true });
    target.removeEventListener('pointerup', released, { capture: true });
    target.removeEventListener('pointercancel', ended, { capture: true });
    target.removeEventListener('click', ended, { capture: true });
    target.clearTimeout(settle);
    pressed = null;
    show();
  };
}

/** The kind of the latest press, already known while its click is still opening a page; null before any press. */
export function lastPointer(): PointerKind | null {
  return pressed;
}

/**
 * Whether the screen should behave as a touch screen: by the last press once there is one. Before any press a
 * touch-first media query decides, or else a touchscreen on a screen narrow enough for the top bar.
 */
export function useTouchInput(): boolean {
  const kind = useSyncExternalStore(subscribe, () => shown);
  const touchFirst = useMediaQuery(TOUCH_FIRST);
  const narrow = useMediaQuery(NARROW);
  if (kind !== null) return kind === 'touch';
  return touchFirst || (narrow && typeof navigator !== 'undefined' && navigator.maxTouchPoints > 0);
}
