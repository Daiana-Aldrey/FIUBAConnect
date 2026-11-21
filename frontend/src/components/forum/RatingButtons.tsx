import { http } from '../../api/http';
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
  /** Oculta el texto "Sin valoraciones aún" (útil en comentarios). */
  hideEmptyLabel?: boolean;
}

export default function RatingButtons({
  contentType,
  contentId,
  initialSummary,
  initialVoteByMe = null,
  onChange,
  disabled = false,
  hideEmptyLabel = false,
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
  const hasInitialData = initialSummary !== undefined;

  // Solo se consulta al servidor si el padre no mandó los datos (listados y detalle ya los traen).
  useEffect(() => {
    if (hasInitialData) return;
    let cancelled = false;
    Promise.all([
      http.get<RatingSummary>(`${baseUrl}/${contentType}/${contentId}/summary`),
      http.get<{ voteType: Vote }>(`${baseUrl}/${contentType}/${contentId}/my-vote`),
    ]).then(([remoteSummary, remoteVote]) => {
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
  }, [contentType, contentId, hasInitialData]);

  const vote = async (nextVote: Exclude<Vote, null>) => {
    if (saving || disabled) return;
    setSaving(true);
    setError(null);
    // Usar ref para evitar race conditions con clicks rápidos
    const currentVote = currentVoteRef.current;
    const selectedVote = currentVote === nextVote ? null : nextVote;
    try {
      const result = selectedVote
        ? await http.post<RatingSummary & { voteType: Vote }>(baseUrl, { contentType, contentId, voteType: selectedVote },
            { fallbackError: 'Error al votar' })
        : await http.delete<RatingSummary & { voteType: Vote }>(`${baseUrl}/${contentType}/${contentId}`,
            { fallbackError: 'Error al retirar voto' });
      const nextSummary = {
        likes: result.likes,
        dislikes: result.dislikes,
        total: result.total,
        noRatings: result.noRatings,
      };
      const newVote = selectedVote ? (result.voteType || null) : null;
      setSummary(nextSummary);
      setVoteByMe(newVote);
      currentVoteRef.current = newVote;
      onChange?.(nextSummary, newVote);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Error al votar');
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
        {!hideEmptyLabel && <span className="rating-empty">Sin valoraciones aún</span>}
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
        <span className="rating-button__count">{summary.likes}</span>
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
        <span className="rating-button__count">{summary.dislikes}</span>
      </button>
    </span>
  );
}