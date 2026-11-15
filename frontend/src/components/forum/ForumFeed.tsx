import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { http } from '../../api/http';
import { HomeIcon } from '../Icons';
import PostCard from './PostCard';
import type { FeedItem, FeedResponse, Vote } from './types';

interface ForumFeedProps {
  /** Cantidad por página. */
  pageSize?: number;
  /** Versión compacta (Home): sin "Ver más", con link a los foros. */
  compact?: boolean;
}

/**
 * Feed "Para vos": publicaciones ordenadas por el grafo de conocimiento del backend
 * (materias, #tags de interés, conexiones, calidad y frescura), cada una con su motivo.
 */
export default function ForumFeed({ pageSize = 10, compact = false }: ForumFeedProps) {
  const [items, setItems] = useState<FeedItem[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback((nextPage: number) => {
    setLoading(true);
    setError(null);
    return http.get<FeedResponse>(`/api/forums/feed?page=${nextPage}&size=${pageSize}`)
      .then(data => {
        setItems(prev => (nextPage === 0 ? data.items : [...prev, ...data.items]));
        setHasMore(data.has_more);
        setPage(nextPage);
      })
      .catch(err => setError(err instanceof Error ? err.message : 'No se pudo cargar el feed.'))
      .finally(() => setLoading(false));
  }, [pageSize]);

  useEffect(() => {
    void load(0);
  }, [load]);

  const updateRating = (id: number, likes: number, dislikes: number, voteByMe: Vote) =>
    setItems(prev => prev.map(item => item.post.id === id
      ? { ...item, post: { ...item.post, likes_count: likes, dislikes_count: dislikes, vote_by_me: voteByMe } }
      : item));

  if (loading && items.length === 0) {
    return (
      <div className="home-empty home-empty--compact">
        <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="sparkle" size={22} /></span>
        <h3>Armando tu feed…</h3>
      </div>
    );
  }

  if (error && items.length === 0) {
    return (
      <div className="home-empty home-empty--compact">
        <p className="inline-error-message" role="alert">{error}</p>
        <button type="button" className="btn btn--secondary" onClick={() => void load(0)}>Reintentar</button>
      </div>
    );
  }

  if (items.length === 0) {
    return (
      <div className="home-empty">
        <span className="home-icon-tile home-icon-tile--blue"><HomeIcon name="sparkle" size={24} /></span>
        <h3>Todavía no hay nada para recomendarte</h3>
        <p>Cargá las materias que cursás en Situación académica o seguí algunos foros para personalizar tu feed.</p>
        <Link to="/foros?tab=explorar" className="btn btn--secondary">Explorar materias</Link>
      </div>
    );
  }

  return (
    <div aria-busy={loading}>
      <div className="foros-list">
        {items.map(item => (
          <PostCard
            key={item.post.id}
            post={item.post}
            showSubject
            reason={item.recommendation_reason}
            onRated={updateRating}
          />
        ))}
      </div>
      {compact ? (
        <div className="foros-feed-footer">
          <Link to="/foros" className="home-text-button">Ver más en Foros <HomeIcon name="arrow-right" size={14} /></Link>
        </div>
      ) : hasMore && (
        <div className="foros-feed-footer">
          <button type="button" className="btn btn--secondary" disabled={loading} onClick={() => void load(page + 1)}>
            {loading ? 'Cargando…' : 'Ver más'}
          </button>
        </div>
      )}
    </div>
  );
}
