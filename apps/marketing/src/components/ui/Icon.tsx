const PATHS = {
  arrow: "M5 12h14M13 6l6 6-6 6",
  check: "M5 12.5l4.5 4.5L19 7.5",
  plus: "M12 5v14M5 12h14",
  minus: "M5 12h14",
  play: "M8.5 5.5v13l10.5-6.500z",
  pause: "M8 6v12M16 6v12",
  close: "M6 6l12 12M18 6L6 18",
  menu: "M4 8h16M4 16h16",
  chevron: "M6 9l6 6 6-6",
  search: "M11 18a7 7 0 100-14 7 7 0 000 14zM20 20l-4-4",
  wifi: "M3 9.5a13 13 0 0118 0M6.5 13a8 8 0 0111 0M10 16.5a3 3 0 014 0",
  wifiOff: "M4 4l16 16M3 9.5A13 13 0 018 6.4M13 6a13 13 0 018 3.500M10 16.5a3 3 0 014 0",
  keyboard: "M3 6h18v12H3zM7 10h.01M10.300 10h.01M13.700 10h.01M17 10h.01M8 14h8",
  globe: "M12 21a9 9 0 100-18 9 9 0 000 18zM3 12h18M12 3c5 5 5 13 0 18M12 3c-5 5-5 13 0 18",
  pill: "M10.500 20.500a5 5 0 01-7-7l10-10a5 5 0 017 7zM8.500 8.500l7 7",
  spark: "M11 3l1.900 5.600L18.500 10.500l-5.600 1.900L11 18l-1.900-5.600L3.500 10.500l5.600-1.900zM18.500 15.500l.9 2.600 2.600.9-2.600.9-.9 2.600-.9-2.600-2.600-.9 2.600-.9z",
  code: "M8 7l-5 5 5 5M16 7l5 5-5 5M13.500 5l-3 14",
  move: "M3 8h13M12 4l4 4-4 4M21 16H8M12 12l-4 4 4 4",
  shield: "M12 3l8 3v6c0 5-3.500 8-8 9-4.500-1-8-4-8-9V6zM8.500 12l2.500 2.500 4.500-5",
  key: "M8 19a4.500 4.500 0 100-9 4.500 4.500 0 000 9zM11.500 11.500L20 3M16 7l3 3",
  chat: "M4 5h16v11H11l-4 4v-4H4z",
  file: "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6",
  users: "M9 11a3.500 3.500 0 100-7 3.500 3.500 0 000 7zM2.500 20c0-4 3-6 6.500-6s6.500 2 6.500 6M16 4.500a3.500 3.500 0 010 6.500M18 14.500c2.300.8 3.500 2.700 3.500 5.500",
  bell: "M6 17V11a6 6 0 0112 0v6l1.500 1.500h-15zM10 21h4",
  printer: "M7 8V3h10v5M5 8h14v9h-3v4H8v-4H5zM8 14h8",
  link: "M10 14a4 4 0 006 0l3-3a4 4 0 00-6-6l-1 1M14 10a4 4 0 00-6 0l-3 3a4 4 0 006 6l1-1",
  eye: "M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12zM12 15a3 3 0 100-6 3 3 0 000 6z",
  clock: "M12 21a9 9 0 100-18 9 9 0 000 18zM12 7v5l3.500 2",
  box: "M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8",
  send: "M4 12l16-8-5 16-3.500-6.500z",
  lock: "M7 11V8a5 5 0 0110 0v3M6 11h12v9H6z",
} as const;

export type IconName = keyof typeof PATHS;

export function Icon({ name, className = "size-5" }: { name: IconName; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" aria-hidden className={className}>
      <path d={PATHS[name]} />
    </svg>
  );
}
