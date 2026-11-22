import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import PageHeading from '../components/PageHeading';
import { HomeIcon } from '../components/Icons';
import ForumRichText from '../components/forum/ForumRichText';
import SaveToLibraryButton from '../components/library/SaveToLibraryButton';
import {
  getCategoryLabel,
  isImageAttachment,
  normalizeActivityItems,
  type ActivityCategory,
  type ActivityItemDto,
  type NormalizedActivityItem,
} from '../components/activity/activityGrouping';
import { MIN_SEARCH_LENGTH, isQueryTooShort } from '../utils/search';
import '../styles/activity-page.css';

type ActivityFilterTab = 'all' | ActivityCategory;

const PAGE_SIZE = 6;

function currentMonthTitle(): string {
  const now = new Date();
  const month = new Intl.DateTimeFormat('es-AR', { month: 'long' }).format(now).toUpperCase();
  return `RESUMEN · ${month} ${now.getFullYear()}`;
}

export default function ActivityPage() {
  const [rawItems, setRawItems] = useState<ActivityItemDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [categoryFilter, setCategoryFilter] = useState<ActivityFilterTab>('all');
  const [subjectFilter, setSubjectFilter] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [expandedClusters, setExpandedClusters] = useState<Record<string, boolean>>({});
  const [currentPage, setCurrentPage] = useState(1);
  const [selectedItem, setSelectedItem] = useState<NormalizedActivityItem | null>(null);

  useEffect(() => {
    let active = true;
    async function loadActivity() {
      setLoading(true);
      try {
        const res = await fetch('/api/activity?page=0&size=100', {
          credentials: 'include',
          headers: { Accept: 'application/json' },
        });
        if (!res.ok) throw new Error('No se pudo cargar la actividad');
        const data: ActivityPageResponse = await res.json();
        if (active) setRawItems(data.items ?? []);
      } catch (e) {
        console.error('Error cargando actividad:', e);
        if (active) setRawItems([]);
      } finally {
        if (active) setLoading(false);
      }
    }
    void loadActivity();
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedItem) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setSelectedItem(null);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [selectedItem]);

  const normalizedItems = useMemo(
    () => normalizeActivityItems(rawItems, true),
    [rawItems]
  );

  const tabCounts = useMemo(() => {
    let publicaciones = 0;
    let comentarios = 0;
    let intercambios = 0;
    for (const item of normalizedItems) {
      if (item.category === 'publicaciones') publicaciones += 1;
      else if (item.category === 'comentarios') comentarios += 1;
      else intercambios += 1;
    }
    return {
      all: normalizedItems.length,
      publicaciones,
      comentarios,
      intercambios,
    };
  }, [normalizedItems]);

  // Totales de participación reales (sin duplicar archivos subidos junto al post)
  const kpiSummary = useMemo(() => {
    const postCreatedIds = new Set<number>();
    for (const item of rawItems) {
      if (item.actionType === 'POST_CREATED') {
        const pid = Number(item.metadata?.post_id ?? item.targetId);
        if (Number.isFinite(pid)) postCreatedIds.add(pid);
      }
    }
    let aportes = 0;
    let respuestas = 0;
    let cambios = 0;
    for (const item of rawItems) {
      if (item.actionType === 'COMMENT_CREATED') {
        respuestas += 1;
      } else if (
        item.actionType === 'MATCH_FOUND' ||
        item.actionType === 'EXCHANGE_REQUEST_SENT' ||
        item.actionType === 'CONNECTION_REQUEST_SENT' ||
        item.actionType === 'CONNECTION_ACCEPTED' ||
        item.actionType === 'CONNECTION_REJECTED'
      ) {
        cambios += 1;
      } else if (item.actionType === 'FILE_UPLOADED') {
        const pid = Number(item.metadata?.post_id ?? item.targetId);
        if (!Number.isFinite(pid) || !postCreatedIds.has(pid)) {
          aportes += 1;
        }
      } else {
        aportes += 1;
      }
    }
    return { aportes, respuestas, cambios };
  }, [rawItems]);

  const subjectBreakdown = useMemo(() => {
    const map = new Map<string, { code: string; name: string; count: number }>();
    for (const item of normalizedItems) {
      if (!item.subjectCode) continue;
      const existing = map.get(item.subjectCode);
      if (existing) {
        existing.count += 1;
        if (!existing.name && item.subjectName) existing.name = item.subjectName;
      } else {
        map.set(item.subjectCode, {
          code: item.subjectCode,
          name: item.subjectName || item.subjectCode,
          count: 1,
        });
      }
    }
    return Array.from(map.values()).sort((a, b) => b.count - a.count || a.code.localeCompare(b.code));
  }, [normalizedItems]);

  const activeSubjectLabel = useMemo(() => {
    if (subjectFilter === 'all') return null;
    const found = subjectBreakdown.find(s => s.code === subjectFilter);
    return found ? `${found.code} · ${found.name}` : subjectFilter;
  }, [subjectFilter, subjectBreakdown]);

  const trimmedSearch = searchQuery.trim().toLowerCase();
  const searchTooShort = isQueryTooShort(trimmedSearch);

  const filteredItems = useMemo(() => {
    return normalizedItems.filter(item => {
      if (categoryFilter !== 'all' && item.category !== categoryFilter) return false;
      if (subjectFilter !== 'all' && item.subjectCode !== subjectFilter) return false;
      if (trimmedSearch) {
        if (searchTooShort) return false;
        const haystack = [
          item.targetTitle,
          item.actionVerb,
          item.subjectCode ?? '',
          item.subjectName ?? '',
          item.quotePreview ?? '',
          ...item.attachments.map(a => a.file_name),
          ...item.subEntries.map(s => s.text),
        ]
          .join(' ')
          .toLowerCase();
        if (!haystack.includes(trimmedSearch)) return false;
      }
      return true;
    });
  }, [normalizedItems, categoryFilter, subjectFilter, trimmedSearch, searchTooShort]);

  const totalPages = Math.max(1, Math.ceil(filteredItems.length / PAGE_SIZE));
  const safePage = Math.min(currentPage, totalPages);
  const startIdx = (safePage - 1) * PAGE_SIZE;
  const pageItems = filteredItems.slice(startIdx, startIdx + PAGE_SIZE);

  const groupedByDay = useMemo(() => {
    const groups: { key: string; label: string; items: NormalizedActivityItem[] }[] = [];
    for (const item of pageItems) {
      let group = groups.find(g => g.key === item.dateKey);
      if (!group) {
        group = { key: item.dateKey, label: item.dateGroupLabel, items: [] };
        groups.push(group);
      }
      group.items.push(item);
    }
    return groups;
  }, [pageItems]);

  function handleCategoryChange(next: ActivityFilterTab) {
    setCategoryFilter(next);
    setCurrentPage(1);
  }

  function handleSubjectToggle(code: string) {
    setSubjectFilter(prev => (prev === code ? 'all' : code));
    setCurrentPage(1);
  }

  function resetAllFilters() {
    setCategoryFilter('all');
    setSubjectFilter('all');
    setSearchQuery('');
    setCurrentPage(1);
  }

  const hasActiveFilters =
    categoryFilter !== 'all' || subjectFilter !== 'all' || searchQuery.trim() !== '';

  return (
    <section className="activity-page" aria-labelledby="activity-page-title">
      <header className="activity-page__header">
        <PageHeading
          id="activity-page-title"
          eyebrow="Tu recorrido en FIUBA Connect"
          title="Mi actividad"
          description="Historial cronológico de tus publicaciones, comentarios, archivos e intercambios."
        />
      </header>

      <section className="activity-toolbar" aria-label="Filtros y búsqueda de actividad">
        <div className="activity-toolbar__top">
          <div className="activity-tabs" role="tablist" aria-label="Filtrar actividad por tipo">
            {(
              [
                ['all', 'Toda la actividad', tabCounts.all],
                ['publicaciones', 'Publicaciones', tabCounts.publicaciones],
                ['comentarios', 'Comentarios', tabCounts.comentarios],
                ['intercambios', 'Matches y solicitudes', tabCounts.intercambios],
              ] as const
            ).map(([key, label, count]) => {
              const active = categoryFilter === key;
              return (
                <button
                  key={key}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  className={`activity-tab${active ? ' activity-tab--active' : ''}`}
                  onClick={() => handleCategoryChange(key)}
                >
                  <span>{label}</span>
                  <span className="activity-tab__count">{count}</span>
                </button>
              );
            })}
          </div>

          <div className="activity-search">
            <span className="activity-search__icon" aria-hidden="true">
              <HomeIcon name="search" size={15} />
            </span>
            <input
              type="text"
              value={searchQuery}
              onChange={e => {
                setSearchQuery(e.target.value);
                setCurrentPage(1);
              }}
              placeholder="Buscar hilo, materia o archivo..."
              aria-label="Buscar en tu actividad"
            />
            {searchQuery && (
              <button
                type="button"
                className="activity-search__clear"
                aria-label="Limpiar búsqueda"
                onClick={() => {
                  setSearchQuery('');
                  setCurrentPage(1);
                }}
              >
                <HomeIcon name="close" size={14} />
              </button>
            )}
          </div>
        </div>

        <div className="activity-toolbar__bottom">
          <div className="activity-toolbar__meta">
            <span className="activity-summary-label">
              {filteredItems.length === 0
                ? '0 resultados'
                : filteredItems.length === 1
                  ? '1 registro encontrado'
                  : `${filteredItems.length} registros encontrados`}
            </span>
            {activeSubjectLabel && (
              <span className="activity-subject-chip">
                <span>Materia: {activeSubjectLabel}</span>
                <button
                  type="button"
                  onClick={() => {
                    setSubjectFilter('all');
                    setCurrentPage(1);
                  }}
                  aria-label="Quitar filtro de materia"
                >
                  <HomeIcon name="close" size={13} />
                </button>
              </span>
            )}
          </div>
        </div>
      </section>

      {loading ? (
        <div className="activity-loading">
          <p>Cargando tu historial de actividad…</p>
        </div>
      ) : (
        <div className="activity-grid">
          <div className="activity-main">
            {filteredItems.length === 0 ? (
              <div className="activity-empty">
                <div className="activity-empty__icon" aria-hidden="true">
                  <HomeIcon name={hasActiveFilters ? 'search' : 'clock'} size={22} />
                </div>
                <h3>
                  {searchTooShort
                    ? `Escribí al menos ${MIN_SEARCH_LENGTH} caracteres para buscar`
                    : hasActiveFilters
                      ? 'No hay registros que coincidan'
                      : 'Todavía no tenés actividad registrada'}
                </h3>
                <p>
                  {searchTooShort
                    ? `Ingresá al menos ${MIN_SEARCH_LENGTH} letras para filtrar tu actividad por hilo, materia o archivo.`
                    : hasActiveFilters
                      ? 'Probá con otra palabra clave o limpiá los filtros seleccionados para volver a ver tu historial completo.'
                      : 'Tus publicaciones, comentarios, archivos adjuntos e intercambios aparecerán acá.'}
                </p>
                {hasActiveFilters && (
                  <button
                    type="button"
                    className="activity-empty__reset"
                    onClick={resetAllFilters}
                  >
                    <HomeIcon name="rotate-ccw" size={14} />
                    <span>Ver toda la actividad</span>
                  </button>
                )}
              </div>
            ) : (
              <>
                <div className="activity-timeline">
                  {groupedByDay.map(group => (
                    <section key={group.key} className="activity-day-card" aria-label={group.label}>
                      <header className="activity-day-card__head">
                        <span>{group.label}</span>
                        <span className="activity-day-card__count">
                          {group.items.length}{' '}
                          {group.items.length === 1 ? 'acción' : 'acciones'}
                        </span>
                      </header>

                      <div className="activity-day-card__rows">
                        {group.items.map(item => {
                          const isCluster = item.subEntries.length > 1;
                          const isExpanded = Boolean(expandedClusters[item.id]);
                          const iconName =
                            item.category === 'comentarios'
                              ? 'message'
                              : item.actionType === 'EXCHANGE_REQUEST_SENT' ||
                                  item.actionType === 'MATCH_FOUND'
                                ? 'swap'
                                : item.actionType.startsWith('CONNECTION_')
                                  ? 'people'
                                  : item.actionType === 'REVIEW_PUBLISHED'
                                    ? 'book'
                                    : item.actionType === 'AGENDA_EVENT_CREATED'
                                      ? 'calendar'
                                      : 'file';

                          return (
                            <article
                              key={item.id}
                              className="activity-row"
                              role="button"
                              tabIndex={0}
                              onClick={() => setSelectedItem(item)}
                              onKeyDown={e => {
                                if (e.key === 'Enter' || e.key === ' ') {
                                  e.preventDefault();
                                  setSelectedItem(item);
                                }
                              }}
                            >
                              <div className="activity-row__left">
                                <div
                                  className={`activity-row__icon activity-row__icon--${item.category}`}
                                  aria-hidden="true"
                                >
                                  <HomeIcon name={iconName as any} size={17} />
                                </div>

                                <div className="activity-row__body">
                                  <div className="activity-row__meta">
                                    {item.subjectCode ? (
                                      <span className="activity-row__subject">
                                        {item.subjectCode}
                                        {item.subjectName ? ` · ${item.subjectName}` : ''}
                                      </span>
                                    ) : (
                                      <span className="activity-row__subject">
                                        {getCategoryLabel(item.category)}
                                      </span>
                                    )}
                                    <time dateTime={item.createdAt} className="activity-row__time">
                                      {item.timeLabel} hs
                                    </time>
                                  </div>

                                  <p className="activity-row__title">
                                    <span className="activity-row__verb">{item.actionVerb}</span>{' '}
                                    <strong>&ldquo;{item.targetTitle}&rdquo;</strong>
                                  </p>

                                  {item.quotePreview && (
                                    <div className="activity-row__quote">
                                      <ForumRichText content={item.quotePreview} compact />
                                    </div>
                                  )}

                                  {item.attachments.length > 0 && (
                                    <div className="activity-row__attachments">
                                      {item.attachments.map(att => (
                                        <span key={att.file_name} className="activity-attachment-chip">
                                          <HomeIcon
                                            name={isImageAttachment(att) ? 'image' : 'paperclip'}
                                            size={13}
                                          />
                                          <span>Adjunto: {att.file_name}</span>
                                        </span>
                                      ))}
                                    </div>
                                  )}

                                  {isCluster && (
                                    <div
                                      className="activity-cluster"
                                      onClick={e => e.stopPropagation()}
                                      onKeyDown={e => e.stopPropagation()}
                                    >
                                      <button
                                        type="button"
                                        className="activity-cluster__toggle"
                                        aria-expanded={isExpanded}
                                        onClick={() =>
                                          setExpandedClusters(prev => ({
                                            ...prev,
                                            [item.id]: !prev[item.id],
                                          }))
                                        }
                                      >
                                        <span>
                                          {isExpanded
                                            ? 'Ocultar detalle'
                                            : item.category === 'comentarios'
                                              ? `Ver los ${item.subEntries.length} comentarios en este hilo`
                                              : `Ver las ${item.subEntries.length} solicitudes`}
                                        </span>
                                        <HomeIcon
                                          name={isExpanded ? 'chevron-up' : 'chevron-down'}
                                          size={14}
                                        />
                                      </button>

                                      {isExpanded && (
                                        <div className="activity-cluster__list">
                                          {item.subEntries.map(sub => (
                                            <div key={sub.id} className="activity-cluster__entry">
                                              <span className="activity-cluster__time">{sub.time} hs</span>
                                              <span className="activity-cluster__text">
                                                <ForumRichText content={sub.text} compact />
                                              </span>
                                            </div>
                                          ))}
                                        </div>
                                      )}
                                    </div>
                                  )}
                                </div>
                              </div>

                              <div className="activity-row__right">
                                <span className="activity-row__cta">
                                  <span>Ver</span>
                                  <HomeIcon name="arrow-right" size={14} />
                                </span>
                              </div>
                            </article>
                          );
                        })}
                      </div>
                    </section>
                  ))}
                </div>

                <footer className="activity-pagination" aria-label="Paginación de actividad">
                  <span className="activity-pagination__info">
                    Mostrando {startIdx + 1}–{startIdx + pageItems.length} de {filteredItems.length}{' '}
                    {filteredItems.length === 1 ? 'registro' : 'registros'}
                  </span>

                  <div className="activity-pagination__controls">
                    <button
                      type="button"
                      className="activity-page-btn"
                      disabled={safePage <= 1}
                      onClick={() => setCurrentPage(p => Math.max(1, p - 1))}
                    >
                      <HomeIcon name="chevron-left" size={14} />
                      <span>Anterior</span>
                    </button>
                    <span className="activity-pagination__label">
                      Página {safePage} de {totalPages}
                    </span>
                    <button
                      type="button"
                      className="activity-page-btn"
                      disabled={safePage >= totalPages}
                      onClick={() => setCurrentPage(p => Math.min(totalPages, p + 1))}
                    >
                      <span>Siguiente</span>
                      <HomeIcon name="chevron" size={14} />
                    </button>
                  </div>
                </footer>
              </>
            )}
          </div>

          <aside className="activity-aside" aria-label="Resumen de actividad">
            <div className="activity-side-card">
              <div className="activity-side-card__head">
                <h2>{currentMonthTitle()}</h2>
                <span className="activity-active-pill">Activo</span>
              </div>

              <div className="activity-kpi-grid">
                <div className="activity-kpi-box">
                  <strong>{kpiSummary.aportes}</strong>
                  <span>Aportes</span>
                </div>
                <div className="activity-kpi-box">
                  <strong>{kpiSummary.respuestas}</strong>
                  <span>Respuestas</span>
                </div>
                <div className="activity-kpi-box activity-kpi-box--teal">
                  <strong>{kpiSummary.cambios}</strong>
                  <span>Cambios</span>
                </div>
              </div>

              <div className="activity-subjects-section">
                <span className="activity-subjects-section__label">Filtrar por materia</span>
                {subjectBreakdown.length === 0 ? (
                  <p className="activity-subjects-empty">
                    Cuando participes en materias aparecerán acá.
                  </p>
                ) : (
                  <div className="activity-subject-list">
                    {subjectBreakdown.map(sub => {
                      const selected = subjectFilter === sub.code;
                      return (
                        <button
                          key={sub.code}
                          type="button"
                          className={`activity-subject-btn${selected ? ' activity-subject-btn--active' : ''}`}
                          onClick={() => handleSubjectToggle(sub.code)}
                        >
                          <span className="activity-subject-btn__name">
                            <strong>{sub.code}</strong> · {sub.name}
                          </span>
                          <span className="activity-subject-btn__count">{sub.count}</span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>

            <div className="activity-side-card activity-privacy-card">
              <div className="activity-privacy-card__icon" aria-hidden="true">
                <HomeIcon name="lock" size={16} />
              </div>
              <div>
                <h3>Historial privado</h3>
                <p>
                  Este registro es personal y te sirve para retomar hilos donde participaste o
                  recuperar archivos que subiste.
                </p>
              </div>
            </div>
          </aside>
        </div>
      )}

      {selectedItem && (
        <div
          className="activity-modal-backdrop"
          role="presentation"
          onClick={() => setSelectedItem(null)}
        >
          <div
            className="activity-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="activity-modal-title"
            onClick={e => e.stopPropagation()}
          >
            <header className="activity-modal__head">
              <div className="activity-modal__badges">
                {selectedItem.subjectCode && (
                  <span className="activity-modal__badge activity-modal__badge--subject">
                    {selectedItem.subjectCode}
                    {selectedItem.subjectName ? ` · ${selectedItem.subjectName}` : ''}
                  </span>
                )}
                <span className="activity-modal__badge activity-modal__badge--cat">
                  {getCategoryLabel(selectedItem.category)}
                </span>
              </div>
              <button
                type="button"
                className="activity-modal__close"
                aria-label="Cerrar detalle"
                onClick={() => setSelectedItem(null)}
              >
                <HomeIcon name="close" size={18} />
              </button>
            </header>

            <div className="activity-modal__body">
              <h3 id="activity-modal-title" className="activity-modal__title">
                {selectedItem.actionVerb} &ldquo;{selectedItem.targetTitle}&rdquo;
              </h3>
              <p className="activity-modal__timestamp">{selectedItem.fullDateLabel}</p>

              {selectedItem.subEntries.length > 1 ? (
                <div className="activity-modal__content activity-modal__content--list">
                  {selectedItem.subEntries.map(sub => (
                    <div key={sub.id} className="activity-modal__subentry">
                      <span className="activity-modal__subtime">{sub.time} hs</span>
                      <ForumRichText content={sub.fullText || sub.text} />
                    </div>
                  ))}
                </div>
              ) : (
                <div className="activity-modal__content">
                  <ForumRichText content={selectedItem.fullDetailBody} />
                </div>
              )}

              {selectedItem.attachments.length > 0 && (
                <div className="activity-modal__extra">
                  <div className="activity-modal__extra-info">
                    <HomeIcon
                      name={isImageAttachment(selectedItem.attachments[0]) ? 'image' : 'paperclip'}
                      size={16}
                    />
                    <span>
                      Archivo adjunto: {selectedItem.attachments.map(a => a.file_name).join(', ')}
                    </span>
                  </div>
                  {selectedItem.postId != null && (
                    <SaveToLibraryButton postId={selectedItem.postId} />
                  )}
                </div>
              )}
            </div>

            <footer className="activity-modal__foot">
              <button
                type="button"
                className="activity-modal__cancel"
                onClick={() => setSelectedItem(null)}
              >
                Cerrar
              </button>
              <Link
                to={selectedItem.linkTo}
                className="activity-modal__primary"
                onClick={() => setSelectedItem(null)}
              >
                <span>{selectedItem.linkLabel}</span>
                <HomeIcon name="arrow-right" size={14} />
              </Link>
            </footer>
          </div>
        </div>
      )}
    </section>
  );
}

interface ActivityPageResponse {
  items: ActivityItemDto[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
}
