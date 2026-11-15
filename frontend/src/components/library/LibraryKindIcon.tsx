import type { LibraryItemKind } from '../../api/library';

const shapes: Record<LibraryItemKind, JSX.Element> = {
  NOTE: <><path d="M5 3h10l4 4v14H5z" /><path d="M8 11h8M8 15h6" /></>,
  LINK: <><path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1" /><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1" /></>,
  IMAGE: <><rect x="3" y="4" width="18" height="16" rx="2" /><circle cx="9" cy="10" r="2" /><path d="m21 17-5-5-9 8" /></>,
  DOCUMENT: <><path d="M14 3H6v18h12V7z" /><path d="M14 3v4h4" /></>,
};

export default function LibraryKindIcon({ kind, size = 20 }: { kind: LibraryItemKind; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {shapes[kind]}
    </svg>
  );
}
