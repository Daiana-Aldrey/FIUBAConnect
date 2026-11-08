import { readCsrfToken } from '../../api/csrf';
import { useEffect, useState, type MouseEvent, useRef } from 'react';
import { ThumbsDownIcon, ThumbsUpIcon } from '../Icons';

type Vote = 'LIKE' | 'DISLIKE' | null;

interface RatingSummary {
  likes: number;
  dislikes: number;
  total: number;
  noRatings: boolean;
}

interface RatingButtonsProps {
  contentType: string;
  contentId: number | string;
  initialSummary?: RatingSummary;
  initialVoteByMe?: Vote;
  onChange?: (summary: RatingSummary, voteByMe: Vote) => void;
  disabled?: boolean;
}

export default function RatingButtons({
  contentType,
  contentId,
  initialSummary,
  initialVoteByMe = null,
  onChange,
  disabled = false,
}: RatingButtonsProps) {
  const [summary, setSummary] = useState<RatingSummary>({
    likes: initialSummary?.likes ?? 0,
    dislikes: initialSummary?.dislikes ?? 0,
    total: initialSummary?.total ?? 0,
    noRatings: initialSummary?.noRatings ?? true,
  });
  const [voteByMe, setVoteByMe] = useState<Vote>(initialVoteByMe);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const currentVoteRef = useRef<Vote>(initialVoteByMe);

  const baseUrl = `/api/forums/ratings`;

  useEffect(() => {
    let cancelled = false;
    Promise.all([
      fetch(`${baseUrl}/${contentType}/${contentId}/summary`, { credentials: 'include' }),
      fetch(`${baseUrl}/${contentType}/${contentId}/my-vote`, { credentials: 'include' }),
    ]).then(async ([summaryResponse, voteResponse]) => {
      if (!summaryResponse.ok || !voteResponse.ok) return;
      const remoteSummary = await summaryResponse.json();
      const remoteVote = await voteResponse.json();
      if (cancelled) return;
      const nextVote = remoteVote.voteType ?? null;
      setSummary({
        likes: remoteSummary.likes,
        dislikes: remoteSummary.dislikes,
        total: remoteSummary.total,
        noRatings: remoteSummary.noRatings,
      });
      setVoteByMe(nextVote);
      currentVoteRef.current = nextVote;
    }).catch(() => undefined);
    return () => { cancelled = true; };
  }, [contentType, contentId]);

  const vote = async (nextVote: Exclude<Vote, null>) => {
    if (saving || disabled) return;
    setSaving(true);
    setError(null);
    // Usar ref para evitar race conditions con clicks rápidos
    const currentVote = currentVoteRef.current;
    const selectedVote = currentVote === nextVote ? null : nextVote;
    try {
      const token = readCsrfToken();
      if (selectedVote) {
        // POST para crear/actualizar voto
        const response = await fetch(baseUrl, {
          method: 'POST',
          credentials: 'include',
          headers: {
            ...(token ? { 'X-XSRF-TOKEN': token } : {}),
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({ contentType, contentId, voteType: selectedVote }),
        });
        if (!response.ok) {
          const err = await response.json().catch(() => ({ message: 'Error al votar' }));
          throw new Error(err.message || 'Error al votar');
        }
        const result = await response.json();
        setSummary({
          likes: result.likes,
          dislikes: result.dislikes,
          total: result.total,
          noRatings: result.noRatings,
        });
        const newVote = result.voteType || null;
        setVoteByMe(newVote);
        currentVoteRef.current = newVote;
        onChange?.({
          likes: result.likes,
          dislikes: result.dislikes,
          total: result.total,
          noRatings: result.noRatings,
        }, newVote);
      } else {
        // DELETE para retirar voto
        const response = await fetch(`${baseUrl}/${contentType}/${contentId}`, {
          method: 'DELETE',
          credentials: 'include',
          headers: {
            ...(token ? { 'X-XSRF-TOKEN': token } : {}),
          },
        });
        if (!response.ok) {
          const err = await response.json().catch(() => ({ message: 'Error al retirar voto' }));
          throw new Error(err.message || 'Error al retirar voto');
        }
        const result = await response.json();
        setSummary({
          likes: result.likes,
          dislikes: result.dislikes,
          total: result.total,
          noRatings: result.noRatings,
        });
        setVoteByMe(null);
        currentVoteRef.current = null;
        onChange?.({
          likes: result.likes,
          dislikes: result.dislikes,
          total: result.total,
          noRatings: result.noRatings,
        }, null);
      }
    } catch (e: any) {
      setError(e.message);
    } finally {
      setSaving(false);
    }
  };

  const stopNavigation = (event: MouseEvent) => {
    event.preventDefault();
    event.stopPropagation();
  };

  if (summary.noRatings && voteByMe === null && !disabled) {
    return (
      <span className="rating-buttons" aria-label="Valorar contenido">
        <span className="rating-empty">Sin valoraciones aún</span>
        <button
          type="button"
          className="rating-button"
          aria-label="Me gusta"
          onClick={event => { stopNavigation(event); void vote('LIKE'); }}
          disabled={saving || disabled}
        >
          <ThumbsUpIcon size={14} />
        </button>
        <button
          type="button"
          className="rating-button"
          aria-label="No me gusta"
          onClick={event => { stopNavigation(event); void vote('DISLIKE'); }}
          disabled={saving || disabled}
        >
          <ThumbsDownIcon size={14} />
        </button>
      </span>
    );
  }

  return (
    <span className="rating-buttons" aria-label="Valorar contenido">
      {error && <span className="rating-error" role="alert">{error}</span>}
      <button
        type="button"
        className={`rating-button${voteByMe === 'LIKE' ? ' rating-button--active' : ''}`}
        aria-label={`Me gusta (${summary.likes})`}
        title={`Me gusta (${summary.likes})`}
        onClick={event => { stopNavigation(event); void vote('LIKE'); }}
        disabled={saving || disabled}
      >
        <ThumbsUpIcon size={14} />
        <span>{summary.likes}</span>
      </button>
      <button
        type="button"
        className={`rating-button${voteByMe === 'DISLIKE' ? ' rating-button--active' : ''}`}
        aria-label={`No me gusta (${summary.dislikes})`}
        title={`No me gusta (${summary.dislikes})`}
        onClick={event => { stopNavigation(event); void vote('DISLIKE'); }}
        disabled={saving || disabled}
      >
        <ThumbsDownIcon size={14} />
        <span>{summary.dislikes}</span>
      </button>
    </span>
  );
}