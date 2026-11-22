import type { JSX, ReactNode } from 'react';

// Íconos simples en SVG (trazo), para no depender de librerías externas.
type IconProps = { size?: number };

const base = (size: number) => ({
  width: size,
  height: size,
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 2,
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
  'aria-hidden': true,
});

export const ArrowRightIcon = ({ size = 22 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M5 12h14" />
    <path d="m13 6 6 6-6 6" />
  </svg>
);

export const CheckIcon = ({ size = 18 }: IconProps) => (
  <svg {...base(size)}>
    <path d="m5 12 5 5 9-10" />
  </svg>
);

export const LockIcon = ({ size = 22 }: IconProps) => (
  <svg {...base(size)}>
    <rect x="5" y="11" width="14" height="10" rx="2" />
    <path d="M8 11V7a4 4 0 0 1 8 0v4" />
  </svg>
);

export const MailIcon = ({ size = 22 }: IconProps) => (
  <svg {...base(size)}>
    <rect x="3" y="5" width="18" height="14" rx="2" />
    <path d="m3 7 9 6 9-6" />
  </svg>
);

export const AlertIcon = ({ size = 22 }: IconProps) => (
  <svg {...base(size)}>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 8v5" />
    <path d="M12 16h.01" />
  </svg>
);

// Íconos de intereses y navegación

export const UsersIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <circle cx="9" cy="8" r="3.5" />
    <path d="M3 20v-1a6 6 0 0 1 12 0v1" />
    <path d="M16 4.5a3.5 3.5 0 0 1 0 7" />
    <path d="M18 14a5 5 0 0 1 3 4.5V20" />
  </svg>
);

export const GridIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <rect x="4" y="4" width="6.5" height="6.5" rx="1.5" />
    <rect x="13.5" y="4" width="6.5" height="6.5" rx="1.5" />
    <rect x="4" y="13.5" width="6.5" height="6.5" rx="1.5" />
    <rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.5" />
  </svg>
);

export const BookIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <rect x="5" y="3" width="14" height="18" rx="2" />
    <path d="M5 17h14" />
  </svg>
);

export const SparkleIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M12 3v6M9 6h6" />
    <path d="M6 13v5M3.5 15.5h5" />
    <path d="M18 13v5M15.5 15.5h5" />
  </svg>
);

export const SearchIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <circle cx="11" cy="11" r="6.5" />
    <path d="m16 16 4.5 4.5" />
  </svg>
);

export const PaletteIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M12 3a9 9 0 1 0 0 18c1.2 0 1.8-.8 1.8-1.7 0-1.1-.9-1.6-.9-2.6 0-1 .8-1.7 1.8-1.7H17a4 4 0 0 0 4-4C21 6.5 17 3 12 3z" />
    <circle cx="7.5" cy="11" r="1" />
    <circle cx="10" cy="7" r="1" />
    <circle cx="14.5" cy="7" r="1" />
  </svg>
);

export const BuildingIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M4 21h16" />
    <path d="M6 21V9l6-5 6 5v12" />
    <path d="M10 12h.01M14 12h.01M10 16h.01M14 16h.01" />
  </svg>
);

export const ChatIcon = ({ size = 26 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M4 4h16v12H9l-5 4z" />
    <path d="M8 9h8M8 12h5" />
  </svg>
);

export const ChevronDownIcon = ({ size = 20 }: IconProps) => (
  <svg {...base(size)}>
    <path d="m6 9 6 6 6-6" />
  </svg>
);

export const ThumbsUpIcon = ({ size = 20 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M7 10v10H4a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2h3Z" />
    <path d="M7 20h8.5a2 2 0 0 0 1.9-1.4l2-6A2 2 0 0 0 17.5 10H14l.8-4.1A2.4 2.4 0 0 0 12.5 3L7 10v10Z" />
  </svg>
);

export const ThumbsDownIcon = ({ size = 20 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M7 14V4H4a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2h3Z" />
    <path d="M7 4h8.5a2 2 0 0 1 1.9 1.4l2 6A2 2 0 0 1 17.5 14H14l.8 4.1A2.4 2.4 0 0 1 12.5 21L7 14V4Z" />
  </svg>
);

export const FileTextIcon = ({ size = 20 }: IconProps) => (
  <svg {...base(size)}>
    <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
    <polyline points="14 2 14 8 20 8" />
    <line x1="16" y1="13" x2="8" y2="13" />
    <line x1="16" y1="17" x2="8" y2="17" />
  </svg>
);

export const CloseIcon = ({ size = 16 }: IconProps) => (
  <svg {...base(size)}>
    <line x1="18" y1="6" x2="6" y2="18" />
    <line x1="6" y1="6" x2="18" y2="18" />
  </svg>
);

// --- Adaptador Dinámico para usar por Nombre ---

export type IconName =
  | 'arrow'
  | 'check'
  | 'lock'
  | 'mail'
  | 'message'
  | 'forum'
  | 'alert'
  | 'users'
  | 'grid'
  | 'book'
  | 'sparkles'
  | 'search'
  | 'palette'
  | 'building'
  | 'chevron-down'
  | 'refresh'
  | 'file'
  | 'close';

interface GenericIconProps {
  name: IconName | string;
  size?: number;
  style?: React.CSSProperties
}

export function Icon({ name, size = 20 }: GenericIconProps): JSX.Element {
  switch (name) {
    case 'arrow':
      return <ArrowRightIcon size={size} />;
    case 'check':
      return <CheckIcon size={size} />;
    case 'lock':
      return <LockIcon size={size} />;
    case 'mail':
      return <MailIcon size={size} />;
    case 'message':
    case 'forum':
      return <ChatIcon size={size} />;
    case 'alert':
      return <AlertIcon size={size} />;
    case 'users':
      return <UsersIcon size={size} />;
    case 'grid':
      return <GridIcon size={size} />;
    case 'book':
      return <BookIcon size={size} />;
    case 'sparkles':
    case 'refresh':
      return <SparkleIcon size={size} />;
    case 'search':
      return <SearchIcon size={size} />;
    case 'palette':
      return <PaletteIcon size={size} />;
    case 'building':
      return <BuildingIcon size={size} />;
    case 'chevron-down':
      return <ChevronDownIcon size={size} />;
    case 'file':
      return <FileTextIcon size={size} />;
    case 'close':
      return <CloseIcon size={size} />;
    default:
      return <GridIcon size={size} />;
  }
}

/* ---- Catálogo por nombre (antes HomeIcon.tsx) ---- */

const homeShapes = {
  home: <><path d="m3 10 9-7 9 7v10H3z" /><path d="M9 20v-7h6v7" /></>,
  calendar: <><rect x="3" y="5" width="18" height="16" rx="2" /><path d="M7 3v4m10-4v4M3 11h18" /></>,
  message: <><path d="M21 4H3v16l5-4h13z" /><path d="M7 8h10M7 12h6" /></>,
  people: <><circle cx="9" cy="7" r="3" /><path d="M3 21v-3a6 6 0 0 1 12 0v3M16 4a3 3 0 0 1 0 6m2 4a5 5 0 0 1 3 4v3" /></>,
  campus: <><path d="M3 21h18M6 21V7l6-4 6 4v14M10 21v-5h4v5M9 9h1m4 0h1m-6 3h1m4 0h1" /></>,
  download: <><path d="M12 3v12m-5-5 5 5 5-5M4 18v3h16v-3" /></>,
  grid: <><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></>,
  plus: <path d="M12 5v14M5 12h14" />,
  chevron: <path d="m9 5 7 7-7 7" />,
  'chevron-left': <path d="m15 5-7 7 7 7" />,
  arrow: <path d="M4 12h16m-6-6 6 6-6 6" />,
  clock: <><circle cx="12" cy="12" r="9" /><path d="M12 7v5l3 2" /></>,
  'map-pin': <><path d="M12 21s-7-6.2-7-12a7 7 0 0 1 14 0c0 5.8-7 12-7 12Z" /><circle cx="12" cy="9" r="2.5" /></>,
  close: <path d="M6 6l12 12M18 6 6 18" />,
  menu: <path d="M4 6h16M4 12h16M4 18h16" />,
  'arrow-left': <path d="M20 12H4m6-6-6 6 6 6" />,
  'arrow-right': <path d="M4 12h16m-6-6 6 6-6 6" />,
  swap: <><path d="m17 3 4 4-4 4" /><path d="M21 7H9" /><path d="m7 21-4-4 4-4" /><path d="M3 17h12" /></>,
  'check-circle': <><circle cx="12" cy="12" r="9" /><path d="m8.5 12 2.5 2.5 4.5-5" /></>,
  'arrow-up': <path d="M12 20V4m-6 6 6-6 6 6" />,
  'arrow-down': <path d="M12 4v16m-6-6 6 6 6-6" />,
  search: <><circle cx="10" cy="10" r="6" /><path d="m15 15 6 6" /></>,
  bell: <><path d="M4 18h16l-2-4V9a6 6 0 0 0-12 0v5zM10 21h4" /></>,
  book: <><rect x="4" y="3" width="16" height="18" rx="2" /><path d="M4 17h16" /></>,
  'book-open': <><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" /><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" /></>,
  compass: <><circle cx="12" cy="12" r="10" /><polygon points="16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76" /></>,
  bookmark: <path d="M6 3h12v18l-6-4-6 4z" />,
  flag: <><path d="M5 21V4" /><path d="M5 4h11l-2 4 2 4H5" /></>,
  copy: <><rect x="9" y="9" width="12" height="12" rx="2" /><path d="M5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1" /></>,
  share: <><circle cx="18" cy="5" r="3" /><circle cx="6" cy="12" r="3" /><circle cx="18" cy="19" r="3" /><path d="m8.6 13.5 6.8 4M15.4 6.5l-6.8 4" /></>,
  filter: <path d="M4 6h16M7 12h10m-7 6h4" />,
  user: <><circle cx="12" cy="8" r="4" /><path d="M4 21a8 8 0 0 1 16 0" /></>,
  sparkle: <><path d="m12 3 2.5 6.5L21 12l-6.5 2.5L12 21l-2.5-6.5L3 12l6.5-2.5zM20 2v4m-2-2h4" /></>,
  eye: <><path d="M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6S2 12 2 12Z" /><circle cx="12" cy="12" r="2.5" /></>,
  'eye-off': <><path d="m3 3 18 18" /><path d="M10.6 6.2A11.5 11.5 0 0 1 12 6c6.5 0 10 6 10 6a18.5 18.5 0 0 1-3.1 3.7M6.2 6.8C3.5 8.4 2 12 2 12s3.5 6 10 6a10.8 10.8 0 0 0 3.4-.5" /><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2" /></>,
  edit: <><path d="m4 16-.8 4.8L8 20l11.5-11.5a2.8 2.8 0 0 0-4-4L4 16Z" /><path d="m13.5 6.5 4 4" /></>,
  trash: <><path d="M3 6h18m-2 0v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6m3 0V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2" /><line x1="10" y1="11" x2="10" y2="17" /><line x1="14" y1="11" x2="14" y2="17" /></>,
  file: <><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" /><polyline points="14 2 14 8 20 8" /><line x1="16" y1="13" x2="8" y2="13" /><line x1="16" y1="17" x2="8" y2="17" /></>,
  x: <><line x1="18" y1="6" x2="6" y2="18" /><line x1="6" y1="6" x2="18" y2="18" /></>,
  sliders: <><line x1="4" y1="21" x2="4" y2="14" /><line x1="4" y1="10" x2="4" y2="3" /><line x1="12" y1="21" x2="12" y2="12" /><line x1="12" y1="8" x2="12" y2="3" /><line x1="20" y1="21" x2="20" y2="16" /><line x1="20" y1="12" x2="20" y2="3" /><line x1="1" y1="14" x2="7" y2="14" /><line x1="9" y1="8" x2="15" y2="8" /><line x1="17" y1="16" x2="23" y2="16" /></>,
  'chevron-down': <path d="m6 9 6 6 6-6" />,
  'chevron-up': <path d="m18 15-6-6-6 6" />,
  'rotate-ccw': <><path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" /><path d="M3 3v5h5" /></>,
  lock: <><rect width="18" height="11" x="3" y="11" rx="2" ry="2" /><path d="M7 11V7a5 5 0 0 1 10 0v4" /></>,
  paperclip: <path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48" />,
  image: <><rect width="18" height="18" x="3" y="3" rx="2" ry="2" /><circle cx="9" cy="9" r="2" /><path d="m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21" /></>,
} satisfies Record<string, ReactNode>;

export type HomeIconName = keyof typeof homeShapes;

/** SVG locales, sin dependencias de iconos. */
export function HomeIcon({ name, size = 20 }: { name: HomeIconName; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      {homeShapes[name]}
    </svg>
  );
}
