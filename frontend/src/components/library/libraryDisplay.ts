import type { LibraryItemKind } from '../../api/library';
import type { LibraryIconName } from './LibraryIcons';

export const KIND_VISUAL: Record<LibraryItemKind, {
  icon: LibraryIconName;
  badgeClass: string;
  iconBoxClass: string;
}> = {
  NOTE: {
    icon: 'file-text',
    badgeClass: 'lib-badge--note',
    iconBoxClass: 'lib-icon-box--note',
  },
  LINK: {
    icon: 'link',
    badgeClass: 'lib-badge--link',
    iconBoxClass: 'lib-icon-box--link',
  },
  IMAGE: {
    icon: 'image',
    badgeClass: 'lib-badge--image',
    iconBoxClass: 'lib-icon-box--image',
  },
  DOCUMENT: {
    icon: 'file-spreadsheet',
    badgeClass: 'lib-badge--document',
    iconBoxClass: 'lib-icon-box--document',
  },
};

export function formatLibraryDate(iso: string): string {
  return new Intl.DateTimeFormat('es-AR', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(new Date(iso));
}

export function formatLibrarySize(bytes: number | null): string {
  if (bytes == null) return '';
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} MB`;
}

export function extractDomain(url: string | null): string {
  if (!url) return 'Recurso externo';
  try {
    return new URL(url.startsWith('http') ? url : `https://${url}`).hostname.replace(/^www\./, '');
  } catch {
    return 'Enlace web';
  }
}

export function fileExtension(fileName: string | null): string {
  if (!fileName || !fileName.includes('.')) return '';
  return fileName.split('.').pop()?.toLowerCase() ?? '';
}

export function isPdfFile(mimeType: string | null, fileName: string | null): boolean {
  return Boolean(mimeType?.includes('pdf') || fileExtension(fileName) === 'pdf');
}

export function isTextReadableFile(mimeType: string | null, fileName: string | null): boolean {
  const ext = fileExtension(fileName);
  return Boolean(
    mimeType === 'text/plain'
    || mimeType === 'text/markdown'
    || mimeType === 'text/csv'
    || ext === 'txt'
    || ext === 'md'
    || ext === 'csv',
  );
}

export function isImageFile(mimeType: string | null, fileName: string | null): boolean {
  return Boolean(
    mimeType?.startsWith('image/')
    || /\.(png|jpe?g|webp|gif)$/i.test(fileName ?? ''),
  );
}
