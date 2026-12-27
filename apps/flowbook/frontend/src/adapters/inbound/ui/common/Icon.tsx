/* 24칸에 선으로 그린 아이콘. 뜻은 늘 옆의 글자나 aria-label이 전하므로 낭독기에는 숨긴다. */
const paths = {
  start: 'M8 5l11 7-11 7z',
  screen: 'M4 5h16v14H4zM4 9h16',
  state: 'M12 4l9 5-9 5-9-5zM3 14l9 5 9-5',
  decision: 'M12 3l9 9-9 9-9-9z',
  process: 'M4 6h16v12H4zM8 6v12M16 6v12',
  external: 'M14 4h6v6M20 4l-9 9M18 14v6H4V6h6',
  end: 'M6 6h12v12H6z',
  user: 'M12 12a4 4 0 100-8 4 4 0 000 8zM4 21c0-4 4-6 8-6s8 2 8 6',
  system:
    'M12 9a3 3 0 100 6 3 3 0 000-6zM12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1',
  time: 'M12 21a9 9 0 100-18 9 9 0 000 18zM12 7v5l3 2',
  popup: 'M3 5h18v14H3zM8 9h8v6H8z',
  sheet: 'M3 4h18v16H3zM3 12h18',
  close: 'M6 6l12 12M18 6L6 18',
  inPlace: 'M4 12a8 8 0 0114-5l2 2M20 4v5h-5M20 12a8 8 0 01-14 5l-2-2M4 20v-5h5',
  info: 'M12 21a9 9 0 100-18 9 9 0 000 18zM12 11v5M12 8v.5',
  stop: 'M8 3h8l5 5v8l-5 5H8l-5-5V8zM12 8v5M12 16v.5',
  todo: 'M5 5h14v14H5z',
  eye: 'M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 15a3 3 0 100-6 3 3 0 000 6z',
  warning: 'M12 4l9 16H3zM12 10v4M12 17v.5',
  comment: 'M4 5h16v11H10l-5 4v-4H4z',
  back: 'M10 6l-6 6 6 6M4 12h16',
  forward: 'M14 6l6 6-6 6M20 12H4',
  plus: 'M12 5v14M5 12h14',
  minus: 'M5 12h14',
  fit: 'M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5',
  sun: 'M12 8a4 4 0 100 8 4 4 0 000-8zM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2',
  moon: 'M20 14A8 8 0 019.500 4 8 8 0 1020 14z',
  check: 'M5 12l5 5 9-10',
  search: 'M11 18a7 7 0 100-14 7 7 0 000 14zM16 16l5 5',
  near: 'M12 15a3 3 0 100-6 3 3 0 000 6zM12 3v3M12 18v3M3 12h3M18 12h3',
  route: 'M6 21a3 3 0 100-6 3 3 0 000 6zM18 9a3 3 0 100-6 3 3 0 000 6zM9 18h6a3 3 0 000-6H9a3 3 0 010-6h6',
  open: 'M6 9l6 6 6-6',
  fold: 'M6 15l6-6 6 6',
  repeat: 'M4 9h13l-3-3M20 15H7l3 3',
  history: 'M4 5v5h5M4.500 10A8 8 0 1112 20M12 8v5l3 2',
} as const;

export type IconName = keyof typeof paths;

export function Icon({ name, size = 16 }: { readonly name: IconName; readonly size?: number }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" width={size} height={size} aria-hidden="true">
      <path d={paths[name]} />
    </svg>
  );
}
