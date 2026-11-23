import UserAvatar from '../UserAvatar';

export default function MatchAvatar({ name, avatarUrl }: { name: string; avatarUrl?: string | null }) {
  return (
    <UserAvatar
      className="suggested-avatar"
      name={name}
      avatarUrl={avatarUrl}
      fallbackMode="single"
      loading="lazy"
    />
  );
}
