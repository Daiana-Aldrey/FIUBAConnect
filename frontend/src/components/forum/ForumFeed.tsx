import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { http } from '../../api/http';
import { ChevronDownIcon, HomeIcon } from '../Icons';
import { MIN_SEARCH_LENGTH, isQueryTooShort } from '../../utils/search';
import PostCard from './PostCard';
import type { FeedItem, FeedResponse, Vote } from './types';

interface ForumFeedProps {
  /** Cantidad por página. */
  pageSize?: number;
  /** Versión compacta (Home): sin "Ver más", con link a los foros. */
  compact?: boolean;
  /** Muestra píldoras de filtro por materia y ordenamiento (Inicio). */
  showControls?: boolean;
  /** Barra unificada de búsqueda, ordenamiento y filtros por tipo/materia (Foros "Para vos"). */
  showFilterBar?: boolean;
  /** Filtro de materia controlado desde el panel lateral. */
  subjectFilter?: string;
  onSubjectFilterChange?: (subjectCode: string) => void;
  /** Mapa código -> nombre para mostrar el chip activo incluso si no hay items visibles. */
  subjectNameByCode?: Record<string, string>;
  /** Notifica los ítems cargados para alimentar widgets laterales. */
  onItemsLoaded?: (items: FeedItem[]) => void;
}

type SortMode = 'RELEVANT' | 'RECENT';
type TypeFilter = 'ALL' | 'QUESTION' | 'MATERIAL';

const normalizeText = (value: string) =>
  value.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '');

/**
 * Feed "Para vos": publicaciones ordenadas por el grafo de conocimiento del backend
 * (materias, #tags de interés, conexiones, calidad y frescura), cada una con su motivo.
 */
export default function ForumFeed({
  pageSize = 8,
  compact = false,
  showControls = false,
  showFilterBar = false,
  subjectFilter: controlledSubjectFilter,
  onSubjectFilterChange,
  subjectNameByCode,
  onItemsLoaded,
}: ForumFeedProps) {
  const [items, setItems] = useState<FeedItem[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [totalElements, setTotalElements] = useState<number | null>(null);
  const [totalPages, setTotalPages] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [internalSubjectFilter, setInternalSubjectFilter] = useState<string>('ALL');
  const [sortMode, setSortMode] = useState<SortMode>('RELEVANT');
  const [typeFilter, setTypeFilter] = useState<TypeFilter>('ALL');
  const [searchQuery, setSearchQuery] = useState('');

  const onItemsLoadedRef = useRef(onItemsLoaded);
  onItemsLoadedRef.current = onItemsLoaded;
  const feedTopRef = useRef<HTMLDivElement | null>(null);

  const subjectFilter = controlledSubjectFilter ?? internalSubjectFilter;
  const setSubjectFilter = useCallback((next: string) => {
    if (controlledSubjectFilter === undefined) {
      setInternalSubjectFilter(next);
    }
    onSubjectFilterChange?.(next);
  }, [controlledSubjectFilter, onSubjectFilterChange]);

  const load = useCallback((nextPage: number, nextSort: SortMode, scrollIntoView = false) => {
    setLoading(true);
    setError(null);
    return http.get<FeedResponse>(`/api/forums/feed?page=${nextPage}&size=${pageSize}&sort=${nextSort}`)
      .then(data => {
        setItems(data.items);
        setHasMore(data.has_more);
        setPage(data.page);
        setTotalElements(typeof data.total_elements === 'number' ? data.total_elements : null);
        setTotalPages(typeof data.total_pages === 'number' ? data.total_pages : null);
        if (nextPage === 0 && controlledSubjectFilter === undefined) {
          setInternalSubjectFilter(prev =>
            prev === 'ALL' || data.items.some(item => item.post.subject.code === prev) ? prev : 'ALL'
          );
        }
        if (scrollIntoView) {
          feedTopRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }
      })
      .catch(err => setError(err instanceof Error ? err.message : 'No se pudo cargar el feed.'))
      .finally(() => setLoading(false));
  }, [pageSize, controlledSubjectFilter]);

  useEffect(() => {
    void load(0, sortMode);
  }, [load, sortMode]);

  useEffect(() => {
    onItemsLoadedRef.current?.(items);
  }, [items]);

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

  const trimmedSearch = searchQuery.trim();
  const searchTooShort = isQueryTooShort(trimmedSearch);

  const visibleItems = useMemo(() => {
    const q = normalizeText(trimmedSearch);
    const filtered = items.filter(item => {
      const post = item.post;
      if (subjectFilter !== 'ALL' && post.subject.code !== subjectFilter) return false;
      if (typeFilter === 'MATERIAL' && post.type !== 'MATERIAL') return false;
      if (typeFilter === 'QUESTION' && post.type === 'MATERIAL') return false;
      if (q) {
        if (searchTooShort) return false;
        const haystack = normalizeText([
          post.title,
          post.excerpt,
          post.subject.name,
          post.subject.code,
          post.professorship?.name ?? '',
          post.author.name,
          post.tags.map(t => t.name).join(' '),
        ].join(' '));
        if (!haystack.includes(q)) return false;
      }
      return true;
    });
    return compact ? filtered.slice(0, pageSize) : filtered;
  }, [items, subjectFilter, typeFilter, trimmedSearch, searchTooShort, compact, pageSize]);

  const activeSubjectLabel = subjectFilter !== 'ALL'
    ? (subjectNameByCode?.[subjectFilter]
      ?? items.find(i => i.post.subject.code === subjectFilter)?.post.subject.name
      ?? subjectFilter)
    : null;

  const resetFilters = () => {
    setSearchQuery('');
    setTypeFilter('ALL');
    setSubjectFilter('ALL');
  };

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
    <div ref={feedTopRef} aria-busy={loading} className={showFilterBar ? 'foros-feed-stack' : undefined}>
      {showFilterBar && (
        <div className="foros-filter-bar" aria-label="Buscar y filtrar publicaciones">
          <div className="foros-filter-bar__top">
            <div className="foros-search">
              <span className="foros-search__icon">
                <HomeIcon name="search" size={16} />
              </span>
              <input
                type="search"
                className="foros-search__input foros-search__input--compact"
                value={searchQuery}
                onChange={event => setSearchQuery(event.target.value)}
                placeholder="Buscar por título, tema, etiqueta o autor..."
                aria-label="Buscar por título, tema, etiqueta o autor"
              />
              {searchQuery && (
                <button
                  type="button"
                  className="foros-search__clear"
                  onClick={() => setSearchQuery('')}
                  aria-label="Limpiar búsqueda"
                >
                  <HomeIcon name="x" size={14} />
                </button>
              )}
            </div>

            <div className="foros-select-wrapper foros-filter-bar__sort">
              <select
                className="foros-select"
                aria-label="Ordenar publicaciones"
                value={sortMode}
                onChange={event => setSortMode(event.target.value as SortMode)}
              >
                <option value="RELEVANT">Relevantes</option>
                <option value="RECENT">Más recientes</option>
              </select>
              <span className="foros-select-icon"><ChevronDownIcon size={16} /></span>
            </div>
          </div>

          <div className="foros-filter-bar__bottom">
            <div className="foros-type-pills" role="group" aria-label="Filtrar por tipo de publicación">
              {([
                { value: 'ALL', label: 'Todas' },
                { value: 'QUESTION', label: 'Consultas' },
                { value: 'MATERIAL', label: 'Materiales' },
              ] as const).map(pill => {
                const active = typeFilter === pill.value;
                return (
                  <button
                    key={pill.value}
                    type="button"
                    aria-pressed={active}
                    className={`foros-type-pill${active ? ' foros-type-pill--active' : ''}`}
                    onClick={() => setTypeFilter(pill.value)}
                  >
                    {pill.label}
                  </button>
                );
              })}

              {activeSubjectLabel && (
                <span className="foros-subject-chip">
                  <span>{activeSubjectLabel}</span>
                  <button
                    type="button"
                    aria-label={`Quitar filtro ${activeSubjectLabel}`}
                    onClick={() => setSubjectFilter('ALL')}
                  >
                    <HomeIcon name="x" size={13} />
                  </button>
                </span>
              )}
            </div>

            <span className="foros-filter-bar__count foros-tabular">
              {visibleItems.length === 1 ? '1 publicación' : `${visibleItems.length} publicaciones`}
            </span>
          </div>
        </div>
      )}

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

      {visibleItems.length === 0 ? (
        <div className="foros-empty-filtered">
          <div className="foros-empty-filtered__icon">
            <HomeIcon name="search" size={22} />
          </div>
          <h3>
            {searchTooShort
              ? `Escribí al menos ${MIN_SEARCH_LENGTH} caracteres para buscar`
              : 'No encontramos publicaciones con esos filtros'}
          </h3>
          <p>
            {searchTooShort
              ? `Ingresá al menos ${MIN_SEARCH_LENGTH} letras para filtrar por título, tema, etiqueta o autor.`
              : 'Probá con otros términos de búsqueda o limpiá los filtros activos para volver a ver toda la actividad de tus materias.'}
          </p>
          <button type="button" className="foros-btn-primary-sm" onClick={resetFilters}>
            <HomeIcon name="rotate-ccw" size={14} />
            <span>Restablecer filtros</span>
          </button>
        </div>
      ) : (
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
      )}

      {compact ? (
        <div className="foros-feed-footer">
          <Link to="/foros" className="home-text-button">Ver más en Foros <HomeIcon name="arrow-right" size={14} /></Link>
        </div>
      ) : (
        <footer className="foros-pagination">
          <span className="foros-pagination__info">
            {totalPages !== null && totalElements !== null
              ? `Página ${page + 1} de ${totalPages || 1} (${totalElements} ${totalElements === 1 ? 'resultado' : 'resultados'})`
              : `Página ${page + 1}`}
          </span>
          <div className="foros-pagination__actions">
            <button
              type="button"
              className="btn btn--secondary"
              disabled={page === 0 || loading}
              onClick={() => void load(Math.max(0, page - 1), sortMode, true)}
            >
              Anterior
            </button>
            <button
              type="button"
              className="btn btn--secondary"
              disabled={(totalPages !== null ? page + 1 >= totalPages : !hasMore) || loading}
              onClick={() => void load(page + 1, sortMode, true)}
            >
              Siguiente
            </button>
          </div>
        </footer>
      )}
    </div>
  );
}
