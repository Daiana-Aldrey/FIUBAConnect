import { useState, type CSSProperties } from 'react';
import { resolveAvatarUrl } from '../api/profile';

export interface UserAvatarProps {
  name: string;
  avatarUrl?: string | null;
  className?: string;
  style?: CSSProperties;
  alt?: string;
  as?: 'div' | 'span';
  /** 'single' toma la primera letra; 'initials' toma primera y última palabra. */
  fallbackMode?: 'single' | 'initials';
  loading?: 'lazy' | 'eager';
  ariaHidden?: boolean;
}

export function getUserInitials(name: string, mode: 'single' | 'initials' = 'initials'): string {
  const trimmed = name.trim();
  if (!trimmed) return 'U';
  if (mode === 'single') return trimmed.charAt(0).toUpperCase();
  const parts = trimmed.split(/\s+/);
  if (parts.length >= 2) {
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }
  return parts[0][0].toUpperCase();
}

/**
 * Renderiza el avatar de un usuario resolviendo tanto URLs externas (DiceBear)
 * como claves internas de almacenamiento ("avatars/..."), con respaldo a iniciales si falla la carga.
 */
export default function UserAvatar({
  name,
  avatarUrl,
  className,
  style,
  alt = '',
  as = 'div',
  fallbackMode = 'initials',
  loading,
  ariaHidden = true,
}: UserAvatarProps) {
  const resolvedUrl = resolveAvatarUrl(avatarUrl);
  const [failedUrl, setFailedUrl] = useState<string | null>(null);
  const showImage = Boolean(resolvedUrl && resolvedUrl !== failedUrl);
  const Tag = as;

  return (
    <Tag className={className} style={style} aria-hidden={ariaHidden || undefined}>
      {showImage ? (
        <img
          src={resolvedUrl!}
          alt={alt}
          loading={loading}
          onError={() => setFailedUrl(resolvedUrl)}
        />
      ) : (
        getUserInitials(name, fallbackMode)
      )}
    </Tag>
  );
}
