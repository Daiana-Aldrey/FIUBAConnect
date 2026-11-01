import { useState, type MouseEvent } from 'react';
import { ThumbsDownIcon, ThumbsUpIcon } from '../Icons';

type Vote = 'LIKE' | 'DISLIKE' | null;

interface VoteButtonsProps {
  endpoint: string;
  likesCount: number;
  dislikesCount: number;
  voteByMe: Vote;
  onChange: (result: { likes_count: number; dislikes_count: number; vote_by_me: Vote }) => void;
}

function readCsrfToken() {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

export default function VoteButtons({
  endpoint,
  likesCount,
  dislikesCount,
  voteByMe,
  onChange,
}: VoteButtonsProps) {
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(false);

  const vote = async (nextVote: Exclude<Vote, null>) => {
    if (saving) return;
    setSaving(true);
    setError(false);
    const selectedVote = voteByMe === nextVote ? null : nextVote;
    try {
      const token = readCsrfToken();
      const response = await fetch(endpoint, {
        method: selectedVote ? 'PUT' : 'DELETE',
        credentials: 'include',
        headers: {
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
          ...(selectedVote ? { 'Content-Type': 'application/json' } : {}),
        },
        ...(selectedVote ? { body: JSON.stringify({ vote: selectedVote }) } : {}),
      });
      if (!response.ok) throw new Error('No se pudo registrar el voto');
      onChange(await response.json());
    } catch {
      setError(true);
    } finally {
      setSaving(false);
    }
  };

  const stopNavigation = (event: MouseEvent) => {
    event.preventDefault();
    event.stopPropagation();
  };

  return (
    <span className="foros-vote-buttons" aria-label="Votar publicación">
      {error && <span className="foros-vote-error" role="status">No se pudo registrar</span>}
      <button
        type="button"
        className={`foros-vote-button${voteByMe === 'LIKE' ? ' foros-vote-button--active' : ''}`}
        aria-label={`Me gusta (${likesCount})`}
        title={`Me gusta (${likesCount})`}
        onClick={event => {
          stopNavigation(event);
          void vote('LIKE');
        }}
        disabled={saving}
      >
        <ThumbsUpIcon size={14} />
        <span>{likesCount}</span>
      </button>
      <button
        type="button"
        className={`foros-vote-button${voteByMe === 'DISLIKE' ? ' foros-vote-button--active' : ''}`}
        aria-label={`No me gusta (${dislikesCount})`}
        title={`No me gusta (${dislikesCount})`}
        onClick={event => {
          stopNavigation(event);
          void vote('DISLIKE');
        }}
        disabled={saving}
      >
        <ThumbsDownIcon size={14} />
        <span>{dislikesCount}</span>
      </button>
    </span>
  );
}
