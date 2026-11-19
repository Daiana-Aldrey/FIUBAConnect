import { useCallback, useEffect, useMemo, useState } from 'react';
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
  /** Muestra píldoras de filtro por materia y ordenamiento (Inicio). */
  showControls?: boolean;
}

type SortMode = 'RELEVANT' | 'RECENT';

/**
 * Feed "Para vos": publicaciones ordenadas por el grafo de conocimiento del backend
 * (materias, #tags de interés, conexiones, calidad y frescura), cada una con su motivo.
 */
export default function ForumFeed({ pageSize = 10, compact = false, showControls = false }: ForumFeedProps) {
  const [items, setItems] = useState<FeedItem[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [subjectFilter, setSubjectFilter] = useState<string>('ALL');
  const [sortMode, setSortMode] = useState<SortMode>('RELEVANT');

  const load = useCallback((nextPage: number, nextSort: SortMode) => {
    setLoading(true);
    setError(null);
    return http.get<FeedResponse>(`/api/forums/feed?page=${nextPage}&size=${pageSize}&sort=${nextSort}`)
      .then(data => {
        setItems(prev => (nextPage === 0 ? data.items : [...prev, ...data.items]));
        setHasMore(data.has_more);
        setPage(nextPage);
        if (nextPage === 0) {
          setSubjectFilter(prev =>
            prev === 'ALL' || data.items.some(item => item.post.subject.code === prev) ? prev : 'ALL'
          );
        }
      })
      .catch(err => setError(err instanceof Error ? err.message : 'No se pudo cargar el feed.'))
      .finally(() => setLoading(false));
  }, [pageSize]);

  useEffect(() => {
    void load(0, sortMode);
  }, [load, sortMode]);

  const updateRating = (id: number, likes: number, dislikes: number, voteByMe: Vote) =>
    setItems(prev => prev.map(item => item.post.id === id
      ? { ...item, post: { ...item.post, likes_count: likes, dislikes_count: dislikes, vote_by_me: voteByMe } }
      : item));

  const subjectOptions = useMemo(() => {
    const map = new Map<string, { code: string; name: string; count: number }>();
    for (const item of items) {
      const s = item.post.subject;
      const existing = map.get(s.code);
      if (existing) {
        existing.count += 1;
      } else {
        map.set(s.code, { code: s.code, name: s.name, count: 1 });
      }
    }
    return Array.from(map.values());
  }, [items]);

  const visibleItems = useMemo(() => {
    if (subjectFilter === 'ALL') return items;
    return items.filter(item => item.post.subject.code === subjectFilter);
  }, [items, subjectFilter]);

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
        <button type="button" className="btn btn--secondary" onClick={() => void load(0, sortMode)}>Reintentar</button>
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
      {showControls && (
        <div className="home-feed-controls">
          <div className="home-feed-filter-select">
            <label htmlFor="home-feed-subject-filter" className="home-feed-filter-label">
              Materia
            </label>
            <select
              id="home-feed-subject-filter"
              className="home-subject-select"
              value={subjectFilter}
              onChange={event => setSubjectFilter(event.target.value)}
            >
              <option value="ALL">Todas las materias ({items.length})</option>
              {subjectOptions.map(subj => (
                <option key={subj.code} value={subj.code}>
                  {subj.name} ({subj.count})
                </option>
              ))}
            </select>
          </div>

          <div className="home-sort-switch" role="group" aria-label="Ordenar publicaciones">
            <button
              type="button"
              className={`home-sort-btn${sortMode === 'RELEVANT' ? ' home-sort-btn--active' : ''}`}
              onClick={() => setSortMode('RELEVANT')}
              aria-pressed={sortMode === 'RELEVANT'}
            >
              Relevantes
            </button>
            <button
              type="button"
              className={`home-sort-btn${sortMode === 'RECENT' ? ' home-sort-btn--active' : ''}`}
              onClick={() => setSortMode('RECENT')}
              aria-pressed={sortMode === 'RECENT'}
            >
              Más recientes
            </button>
          </div>
        </div>
      )}

      <div className="foros-list">
        {visibleItems.map(item => (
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
          <button type="button" className="btn btn--secondary" disabled={loading} onClick={() => void load(page + 1, sortMode)}>
            {loading ? 'Cargando…' : 'Ver más'}
          </button>
        </div>
      )}
    </div>
  );
}
