import { useState } from 'react';
import { resolveAvatarUrl } from '../../api/profile';

export default function MatchAvatar({ name, avatarUrl }: { name: string; avatarUrl?: string | null }) {
  const url = resolveAvatarUrl(avatarUrl);
  const [failedUrl, setFailedUrl] = useState<string | null>(null);

  return <div className="suggested-avatar" aria-hidden="true">
    {url && url !== failedUrl
      ? <img src={url} alt="" loading="lazy" onError={() => setFailedUrl(url)} />
      : name.trim().charAt(0).toUpperCase()}
  </div>;
}
