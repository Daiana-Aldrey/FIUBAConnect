import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { http } from '../api/http';
import SubjectSelect, { type SubjectOption } from '../components/SubjectSelect';
import ForumRichText from '../components/forum/ForumRichText';
import LibraryDetailModal from '../components/library/LibraryDetailModal';
import { LibraryIcon } from '../components/library/LibraryIcons';
import LibraryItemForm from '../components/library/LibraryItemForm';
import {
  KIND_VISUAL,
  extractDomain,
  formatLibraryDate,
  formatLibrarySize,
} from '../components/library/libraryDisplay';
import { SUCCESS_TOAST_DURATION, useAutoDismiss } from '../hooks/useAutoDismiss';
import { MIN_SEARCH_LENGTH, MIN_SEARCH_HINT, isQueryTooShort } from '../utils/search';
import {
  KIND_LABELS,
  MATERIAL_KIND_LABELS,
  deleteLibraryItem,
  getLibraryItem,
  libraryFileUrl,
  listLibraryItems,
  type LibraryFilters,
  type LibraryItem,
  type LibraryItemKind,
  type LibraryItemOrigin,
  type LibraryPage as LibraryPageData,
  type MaterialKind,
} from '../api/library';
import '../styles/library.css';

const ORIGIN_TABS: { value: LibraryItemOrigin | ''; label: string }[] = [
  { value: '', label: 'Todos' },
  { value: 'OWN', label: 'Míos' },
  { value: 'COMMUNITY', label: 'De la comunidad' },
];

const KIND_OPTIONS: LibraryItemKind[] = ['NOTE', 'LINK', 'IMAGE', 'DOCUMENT'];
const MATERIAL_OPTIONS = Object.keys(MATERIAL_KIND_LABELS) as MaterialKind[];

type ViewMode = 'grid' | 'list';

function readStoredViewMode(): ViewMode {
  try {
    return localStorage.getItem('fiuba_library_view') === 'list' ? 'list' : 'grid';
  } catch {
    return 'grid';
  }
}

export default function LibraryPage() {
  const [filters, setFilters] = useState<Required<Omit<LibraryFilters, 'page'>>>({
    q: '',
    origin: '',
    kind: '',
    subject_code: '',
    material_kind: '',
    sort: 'recent',
  });
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [viewMode, setViewMode] = useState<ViewMode>(readStoredViewMode);
  const [openPopover, setOpenPopover] = useState<'kind' | 'material_kind' | null>(null);

  const [data, setData] = useState<LibraryPageData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [subjects, setSubjects] = useState<SubjectOption[]>([]);

  const [editing, setEditing] = useState<LibraryItem | null | undefined>(undefined);
  const [createPreset, setCreatePreset] = useState<{
    kind?: LibraryItemKind;
    materialKind?: MaterialKind | '';
  }>({});
  const [searchParams, setSearchParams] = useSearchParams();
  const [viewing, setViewing] = useState<LibraryItem | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<number | null>(null);
  const [toast, setToast] = useAutoDismiss<string>('', SUCCESS_TOAST_DURATION);
  const [actionError, setActionError] = useAutoDismiss<string>('', 4000);

  const filterPopoversRef = useRef<HTMLDivElement>(null);

  const clearItemParam = useCallback(() => {
    setSearchParams(prev => {
      if (!prev.has('item')) return prev;
      const next = new URLSearchParams(prev);
      next.delete('item');
      return next;
    }, { replace: true });
  }, [setSearchParams]);

  const clearItemParamRef = useRef(clearItemParam);
  clearItemParamRef.current = clearItemParam;

  const itemParam = searchParams.get('item');
  useEffect(() => {
    if (!itemParam) return;

    const targetId = Number(itemParam);
    if (!Number.isInteger(targetId) || targetId <= 0) {
      clearItemParamRef.current();
      return;
    }

    let cancelled = false;
    getLibraryItem(targetId)
      .then(item => {
        if (!cancelled) setViewing(item);
      })
      .catch(() => {
        if (!cancelled) {
          setActionError('No se pudo abrir el material solicitado o ya no existe.');
          clearItemParamRef.current();
        }
      });
    return () => { cancelled = true; };
  }, [itemParam, setActionError]);

  useEffect(() => {
    http.get<{ code: string; name: string }[]>('/api/forums/subjects')
      .then(list =>
        setSubjects(
          list
            .map(s => ({ id: s.code, name: s.name, detail: s.code }))
            .sort((a, b) => a.name.localeCompare(b.name, 'es')),
        ))
      .catch(() => setSubjects([]));
  }, []);

  const searchTooShort = isQueryTooShort(search);

  useEffect(() => {
    const trimmed = search.trim();
    const nextQ = trimmed.length >= MIN_SEARCH_LENGTH ? trimmed : '';
    const timer = window.setTimeout(() => {
      setFilters(prev => (prev.q === nextQ ? prev : { ...prev, q: nextQ }));
      setPage(0);
    }, 250);
    return () => window.clearTimeout(timer);
  }, [search]);

  useEffect(() => {
    if (!openPopover) return;
    function onPointerDown(event: PointerEvent) {
      if (!filterPopoversRef.current?.contains(event.target as Node)) {
        setOpenPopover(null);
      }
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') setOpenPopover(null);
    }
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [openPopover]);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    listLibraryItems({ ...filters, page })
      .then(setData)
      .catch(() => setError('No se pudo cargar tu biblioteca. Intentá nuevamente.'))
      .finally(() => setLoading(false));
  }, [filters, page]);

  useEffect(() => {
    if (searchTooShort || filters.q !== search.trim()) return;
    load();
  }, [load, searchTooShort, search, filters.q]);

  function updateFilter<K extends keyof typeof filters>(key: K, value: (typeof filters)[K]) {
    setFilters(prev => ({ ...prev, [key]: value }));
    setPage(0);
  }

  function changeViewMode(mode: ViewMode) {
    setViewMode(mode);
    try {
      localStorage.setItem('fiuba_library_view', mode);
    } catch {
      // Ignorar si storage está bloqueado
    }
  }

  function resetAllFilters() {
    setSearch('');
    setFilters(prev => ({
      q: '',
      origin: '',
      kind: '',
      subject_code: '',
      material_kind: '',
      sort: prev.sort,
    }));
    setPage(0);
    setOpenPopover(null);
  }

  function openCreateModal(preset: { kind?: LibraryItemKind; materialKind?: MaterialKind | '' } = {}) {
    setCreatePreset(preset);
    setEditing(null);
    setOpenPopover(null);
  }

  async function removeItem(item: LibraryItem) {
    try {
      setActionError('');
      await deleteLibraryItem(item.id);
      setConfirmDeleteId(null);
      if (viewing?.id === item.id) {
        setViewing(null);
        clearItemParam();
      }
      setToast(
        item.origin === 'COMMUNITY'
          ? 'Quitado de tu biblioteca. La publicación sigue en el foro.'
          : 'Material eliminado de tu biblioteca.',
      );
      if (data && data.items.length === 1 && page > 0) setPage(page - 1);
      else load();
    } catch {
      setConfirmDeleteId(null);
      if (viewing?.id === item.id) {
        setViewing(null);
        clearItemParam();
      }
      setActionError('No se pudo eliminar. Intentá nuevamente.');
    }
  }

  const totalItems = data
    ? Object.values(data.origin_counts).reduce((sum, n) => sum + n, 0)
    : 0;
  const hasFilters = Boolean(
    searchTooShort || filters.q || filters.origin || filters.kind || filters.subject_code || filters.material_kind,
  );
  const selectedSubjectObj = subjects.find(s => s.id === filters.subject_code);
  const isCompletelyEmpty = Boolean(data && totalItems === 0 && !hasFilters && !loading);

  return (
    <div className="lib-page">
      {editing !== undefined && (
        <LibraryItemForm
          item={editing}
          initialKind={createPreset.kind}
          initialMaterialKind={createPreset.materialKind}
          subjects={subjects}
          onClose={() => setEditing(undefined)}
          onSaved={(saved, created) => {
            setEditing(undefined);
            if (viewing?.id === saved.id) setViewing(saved);
            setToast(created ? 'Material guardado en tu biblioteca.' : 'Material actualizado correctamente.');
            if (created) {
              setFilters(prev => ({ ...prev, sort: 'recent' }));
              setPage(0);
            }
            load();
          }}
        />
      )}

      {viewing && (
        <LibraryDetailModal
          item={viewing}
          onClose={() => {
            setViewing(null);
            clearItemParam();
          }}
          onEdit={() => {
            const target = viewing;
            setViewing(null);
            clearItemParam();
            setEditing(target);
          }}
          onDelete={removeItem}
        />
      )}

      {toast && (
        <div className="toast-notification toast-notification--success" role="status">
          {toast}
        </div>
      )}

      {/* 1. CABECERA DE SECCIÓN */}
      <section className="lib-header">
        <div className="lib-header__info">
          <p className="lib-header__eyebrow">Espacio personal</p>
          <div className="lib-header__title-row">
            <h1>Mi biblioteca</h1>
            <span className="lib-privacy-pill">
              <LibraryIcon name="lock" size={12} />
              <span>Privado · Solo vos podés ver lo que guardás acá</span>
            </span>
          </div>
        </div>

        <button type="button" className="lib-btn lib-btn--primary lib-btn--cta" onClick={() => openCreateModal()}>
          <LibraryIcon name="plus" size={16} strokeWidth={2.4} />
          <span>Agregar material</span>
        </button>
      </section>

      {actionError && (
        <p className="inline-error-message" role="alert">
          {actionError}
        </p>
      )}

      {/* 2 y 3. PESTAÑAS DE ORIGEN Y BARRA UNIFICADA (se ocultan si biblioteca tiene 0 elementos) */}
      {!isCompletelyEmpty && (
        <div className="lib-controls">
          <div className="lib-tabs-bar">
            <div className="lib-tabs" role="tablist" aria-label="Filtrar por origen del material">
              {ORIGIN_TABS.map(tab => {
                const active = filters.origin === tab.value;
                const count = tab.value === ''
                  ? totalItems
                  : (data?.origin_counts[tab.value] ?? 0);
                return (
                  <button
                    key={tab.value || 'ALL'}
                    type="button"
                    role="tab"
                    aria-selected={active}
                    className={`lib-tab${active ? ' lib-tab--active' : ''}`}
                    onClick={() => updateFilter('origin', tab.value)}
                  >
                    <span>{tab.label}</span>
                    <span className="lib-tab__count">{data ? count : '–'}</span>
                  </button>
                );
              })}
            </div>

            {data && (
              <div className="lib-summary" aria-live="polite">
                {searchTooShort
                  ? 'Mostrando 0 materiales'
                  : data.total_pages > 1
                    ? `Mostrando ${data.items.length} de ${data.total_elements} materiales`
                    : data.total_elements === 1
                      ? 'Mostrando 1 material'
                      : `Mostrando ${data.total_elements} materiales`}
              </div>
            )}
          </div>

          <section className="lib-toolbar" aria-label="Buscar y filtrar">
            <div className="lib-toolbar__top">
              <div className="lib-search-wrap">
                <LibraryIcon name="search" size={16} className="lib-search-wrap__icon" />
                <input
                  type="search"
                  value={search}
                  placeholder="Buscar por título o contenido..."
                  aria-label="Buscar por título o contenido"
                  className="lib-search-input"
                  onChange={event => setSearch(event.target.value)}
                />
                {search && (
                  <button
                    type="button"
                    className="lib-search-clear"
                    aria-label="Limpiar búsqueda"
                    onClick={() => {
                      setSearch('');
                      updateFilter('q', '');
                    }}
                  >
                    <LibraryIcon name="x" size={14} />
                  </button>
                )}
              </div>

              <div className="lib-toolbar__right">
                <div className="lib-toolbar__subject">
                  <SubjectSelect
                    id="lib-filter-subject"
                    value={filters.subject_code}
                    subjects={subjects}
                    placeholder="Todas las materias"
                    onChange={value => updateFilter('subject_code', value)}
                  />
                </div>

                <div className="lib-select-wrap lib-toolbar__sort">
                  <select
                    className="lib-select"
                    aria-label="Ordenar materiales"
                    value={filters.sort}
                    onChange={event => updateFilter('sort', event.target.value as typeof filters.sort)}
                  >
                    <option value="recent">Más recientes</option>
                    <option value="old">Más antiguos</option>
                    <option value="az">Alfabético (A-Z)</option>
                  </select>
                  <LibraryIcon name="chevron-down" size={15} className="lib-select-chevron" />
                </div>

                <div className="lib-view-switch" role="group" aria-label="Cambiar vista">
                  <button
                    type="button"
                    className={`lib-view-btn${viewMode === 'grid' ? ' lib-view-btn--active' : ''}`}
                    title="Vista en cuadrícula"
                    aria-pressed={viewMode === 'grid'}
                    onClick={() => changeViewMode('grid')}
                  >
                    <LibraryIcon name="layout-grid" size={15} />
                    <span>Cuadrícula</span>
                  </button>
                  <button
                    type="button"
                    className={`lib-view-btn${viewMode === 'list' ? ' lib-view-btn--active' : ''}`}
                    title="Vista en lista"
                    aria-pressed={viewMode === 'list'}
                    onClick={() => changeViewMode('list')}
                  >
                    <LibraryIcon name="list" size={15} />
                    <span>Lista</span>
                  </button>
                </div>
              </div>
            </div>

            <div className="lib-toolbar__filters" ref={filterPopoversRef}>
              <span className="lib-filters-label">
                <LibraryIcon name="sliders-horizontal" size={14} />
                <span>Filtros:</span>
              </span>

              {/* Dropdown Tipo */}
              <div className="lib-popover-anchor">
                <button
                  type="button"
                  aria-expanded={openPopover === 'kind'}
                  className={`lib-filter-btn${filters.kind ? ' lib-filter-btn--active' : ''}`}
                  onClick={() => setOpenPopover(curr => (curr === 'kind' ? null : 'kind'))}
                >
                  <span>Tipo</span>
                  {filters.kind && <span className="lib-filter-btn__badge">1</span>}
                  <LibraryIcon name="chevron-down" size={14} className="lib-filter-btn__chev" />
                </button>

                {openPopover === 'kind' && (
                  <div className="lib-popover" role="menu" aria-label="Tipo de material">
                    <div className="lib-popover__title">Tipo de material</div>
                    {KIND_OPTIONS.map(kind => {
                      const active = filters.kind === kind;
                      return (
                        <button
                          key={kind}
                          type="button"
                          role="menuitemcheckbox"
                          aria-checked={active}
                          className={`lib-popover__option${active ? ' lib-popover__option--active' : ''}`}
                          onClick={() => {
                            updateFilter('kind', active ? '' : kind);
                            setOpenPopover(null);
                          }}
                        >
                          <span className="lib-popover__option-label">
                            <span>{KIND_LABELS[kind]}</span>
                            {data && (
                              <span className="lib-popover__count">{data.counts[kind] ?? 0}</span>
                            )}
                          </span>
                          <span className={`lib-popover__check${active ? ' lib-popover__check--on' : ''}`}>
                            {active && <LibraryIcon name="check" size={11} strokeWidth={2.5} />}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>

              {/* Dropdown Clasificación */}
              <div className="lib-popover-anchor">
                <button
                  type="button"
                  aria-expanded={openPopover === 'material_kind'}
                  className={`lib-filter-btn${filters.material_kind ? ' lib-filter-btn--active' : ''}`}
                  onClick={() => setOpenPopover(curr => (curr === 'material_kind' ? null : 'material_kind'))}
                >
                  <span>Clasificación</span>
                  {filters.material_kind && <span className="lib-filter-btn__badge">1</span>}
                  <LibraryIcon name="chevron-down" size={14} className="lib-filter-btn__chev" />
                </button>

                {openPopover === 'material_kind' && (
                  <div className="lib-popover lib-popover--wide" role="menu" aria-label="Clasificación académica">
                    <div className="lib-popover__title">Clasificación académica</div>
                    {MATERIAL_OPTIONS.map(value => {
                      const active = filters.material_kind === value;
                      return (
                        <button
                          key={value}
                          type="button"
                          role="menuitemcheckbox"
                          aria-checked={active}
                          className={`lib-popover__option${active ? ' lib-popover__option--active' : ''}`}
                          onClick={() => {
                            updateFilter('material_kind', active ? '' : value);
                            setOpenPopover(null);
                          }}
                        >
                          <span>{MATERIAL_KIND_LABELS[value]}</span>
                          <span className={`lib-popover__check${active ? ' lib-popover__check--on' : ''}`}>
                            {active && <LibraryIcon name="check" size={11} strokeWidth={2.5} />}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>

              {/* Chips activos removibles */}
              <div className="lib-active-chips">
                {filters.subject_code && (
                  <span className="lib-active-chip">
                    <span>Materia: {selectedSubjectObj?.name ?? filters.subject_code}</span>
                    <button
                      type="button"
                      aria-label="Quitar filtro de materia"
                      onClick={() => updateFilter('subject_code', '')}
                    >
                      <LibraryIcon name="x" size={12} />
                    </button>
                  </span>
                )}
                {filters.kind && (
                  <span className="lib-active-chip">
                    <span>Tipo: {KIND_LABELS[filters.kind]}</span>
                    <button
                      type="button"
                      aria-label={`Quitar filtro ${KIND_LABELS[filters.kind]}`}
                      onClick={() => updateFilter('kind', '')}
                    >
                      <LibraryIcon name="x" size={12} />
                    </button>
                  </span>
                )}
                {filters.material_kind && (
                  <span className="lib-active-chip">
                    <span>Clasificación: {MATERIAL_KIND_LABELS[filters.material_kind]}</span>
                    <button
                      type="button"
                      aria-label={`Quitar filtro ${MATERIAL_KIND_LABELS[filters.material_kind]}`}
                      onClick={() => updateFilter('material_kind', '')}
                    >
                      <LibraryIcon name="x" size={12} />
                    </button>
                  </span>
                )}
              </div>

              {hasFilters && (
                <button type="button" className="lib-clear-btn" onClick={resetAllFilters}>
                  Limpiar filtros
                </button>
              )}
            </div>
          </section>
        </div>
      )}

      {/* 4. CONTENIDO PRINCIPAL */}
      <section aria-live="polite">
        {error ? (
          <div className="lib-empty-card">
            <div className="lib-empty-card__icon">
              <LibraryIcon name="alert-circle" size={26} />
            </div>
            <h2>No pudimos cargar tu biblioteca</h2>
            <p>{error}</p>
            <button type="button" className="lib-btn lib-btn--primary" onClick={load}>
              <LibraryIcon name="rotate-ccw" size={15} />
              <span>Reintentar</span>
            </button>
          </div>
        ) : loading && !data ? (
          <div className="lib-loading" role="status">
            <div className="lib-skeleton-grid">
              {[1, 2, 3].map(n => <div key={n} className="lib-skeleton-card" />)}
            </div>
          </div>
        ) : isCompletelyEmpty ? (
          <div className="lib-welcome-empty">
            <div className="lib-welcome-empty__inner">
              <div className="lib-welcome-empty__icon">
                <LibraryIcon name="book-open-check" size={30} />
              </div>
              <h2>Tu biblioteca personal está lista para empezar</h2>
              <p>
                Guardá tus apuntes de cursada, ejercicios resueltos, enlaces útiles o resúmenes de la comunidad FIUBA en un solo lugar privado y organizado por materia.
              </p>

              <div className="lib-quick-actions">
                <button
                  type="button"
                  className="lib-quick-card"
                  onClick={() => openCreateModal({ kind: 'NOTE' })}
                >
                  <span className="lib-quick-card__icon lib-quick-card__icon--note">
                    <LibraryIcon name="file-text" size={18} />
                  </span>
                  <strong>Crear primera nota</strong>
                  <span>Anotá fórmulas, ideas o recordatorios rápidos.</span>
                </button>

                <button
                  type="button"
                  className="lib-quick-card"
                  onClick={() => openCreateModal({ kind: 'DOCUMENT', materialKind: 'APUNTE' })}
                >
                  <span className="lib-quick-card__icon lib-quick-card__icon--doc">
                    <LibraryIcon name="file-up" size={18} />
                  </span>
                  <strong>Subir un apunte</strong>
                  <span>Adjuntá PDFs o guías resueltas de cursada.</span>
                </button>

                <button
                  type="button"
                  className="lib-quick-card"
                  onClick={() => openCreateModal({ kind: 'IMAGE' })}
                >
                  <span className="lib-quick-card__icon lib-quick-card__icon--image">
                    <LibraryIcon name="image-plus" size={18} />
                  </span>
                  <strong>Subir una imagen</strong>
                  <span>Guardá capturas de clase o diagramas del pizarrón.</span>
                </button>

                <button
                  type="button"
                  className="lib-quick-card"
                  onClick={() => openCreateModal({ kind: 'LINK' })}
                >
                  <span className="lib-quick-card__icon lib-quick-card__icon--link">
                    <LibraryIcon name="link" size={18} />
                  </span>
                  <strong>Guardar un enlace</strong>
                  <span>Marcá repositorios, videos o drives de cátedra.</span>
                </button>
              </div>
            </div>
          </div>
        ) : searchTooShort ? (
          <div className="lib-empty-card">
            <div className="lib-empty-card__icon">
              <LibraryIcon name="search" size={26} />
            </div>
            <h2>Escribí al menos {MIN_SEARCH_LENGTH} caracteres para buscar</h2>
            <p>{MIN_SEARCH_HINT}</p>
            <button type="button" className="lib-btn lib-btn--primary" onClick={resetAllFilters}>
              <LibraryIcon name="rotate-ccw" size={15} />
              <span>Limpiar filtros</span>
            </button>
          </div>
        ) : data && data.items.length === 0 ? (
          <div className="lib-empty-card">
            <div className="lib-empty-card__icon">
              <LibraryIcon name="search-x" size={26} />
            </div>
            <h2>No hay elementos que coincidan</h2>
            <p>
              Probá ajustando los filtros activos o limpiá la búsqueda para volver a ver tus materiales guardados.
            </p>
            <button type="button" className="lib-btn lib-btn--primary" onClick={resetAllFilters}>
              <LibraryIcon name="rotate-ccw" size={15} />
              <span>Limpiar filtros</span>
            </button>
          </div>
        ) : data && (
          <>
            <div
              className={viewMode === 'grid' ? 'lib-grid' : 'lib-list'}
              aria-busy={loading}
            >
              {data.items.map(item =>
                viewMode === 'grid' ? (
                  <LibraryGridCard
                    key={item.id}
                    item={item}
                    confirming={confirmDeleteId === item.id}
                    onOpen={() => setViewing(item)}
                    onEdit={() => {
                      setConfirmDeleteId(null);
                      setEditing(item);
                    }}
                    onAskDelete={() => setConfirmDeleteId(item.id)}
                    onCancelDelete={() => setConfirmDeleteId(null)}
                    onDelete={() => removeItem(item)}
                  />
                ) : (
                  <LibraryListRow
                    key={item.id}
                    item={item}
                    confirming={confirmDeleteId === item.id}
                    onOpen={() => setViewing(item)}
                    onEdit={() => {
                      setConfirmDeleteId(null);
                      setEditing(item);
                    }}
                    onAskDelete={() => setConfirmDeleteId(item.id)}
                    onCancelDelete={() => setConfirmDeleteId(null)}
                    onDelete={() => removeItem(item)}
                  />
                ),
              )}
            </div>

            {data.total_pages > 1 && (
              <footer className="lib-pagination">
                <button
                  type="button"
                  className="lib-btn lib-btn--outline lib-btn--sm"
                  disabled={page === 0}
                  onClick={() => setPage(page - 1)}
                >
                  Anterior
                </button>
                <span>Página {page + 1} de {data.total_pages}</span>
                <button
                  type="button"
                  className="lib-btn lib-btn--outline lib-btn--sm"
                  disabled={page + 1 >= data.total_pages}
                  onClick={() => setPage(page + 1)}
                >
                  Siguiente
                </button>
              </footer>
            )}
          </>
        )}
      </section>
    </div>
  );
}

interface CardActionsProps {
  item: LibraryItem;
  confirming: boolean;
  onOpen: () => void;
  onEdit: () => void;
  onAskDelete: () => void;
  onCancelDelete: () => void;
  onDelete: () => void;
}

function LibraryGridCard({
  item,
  confirming,
  onOpen,
  onEdit,
  onAskDelete,
  onCancelDelete,
  onDelete,
}: CardActionsProps) {
  const isCommunity = item.origin === 'COMMUNITY';
  const hasOwnFile = !isCommunity && (item.kind === 'IMAGE' || item.kind === 'DOCUMENT');
  const visual = KIND_VISUAL[item.kind];

  return (
    <article
      className="lib-card"
      tabIndex={0}
      role="button"
      onClick={onOpen}
      onKeyDown={event => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          onOpen();
        }
      }}
    >
      <div className="lib-card__top">
        <div className="lib-card__badges">
          <span className={`lib-badge ${visual.badgeClass}`}>
            <LibraryIcon name={visual.icon} size={12} />
            <span>{KIND_LABELS[item.kind]}</span>
          </span>
          {item.material_kind && (
            <span className="lib-badge lib-badge--neutral">
              {MATERIAL_KIND_LABELS[item.material_kind]}
            </span>
          )}
        </div>

        {isCommunity ? (
          <span className="lib-origin-pill lib-origin-pill--community" title="Guardado desde la comunidad FIUBA">
            <LibraryIcon name="users" size={12} />
            <span>Comunidad</span>
          </span>
        ) : (
          <span className="lib-origin-pill lib-origin-pill--own" title="Material propio">
            <LibraryIcon name="user" size={12} />
            <span>Mío</span>
          </span>
        )}
      </div>

      {item.subject && (
        <div className="lib-card__subject">
          {item.subject.name}
        </div>
      )}

      <h3 className="lib-card__title">{item.title}</h3>

      {/* Vista previa enriquecida según tipo y origen */}
      {item.kind === 'LINK' && item.url ? (
        <div className="lib-preview-box lib-preview-box--link">
          <div className="lib-preview-box__icon lib-preview-box__icon--link">
            <LibraryIcon name="external-link" size={15} />
          </div>
          <div className="lib-preview-box__text">
            <strong>{extractDomain(item.url)}</strong>
            <span>{item.url}</span>
          </div>
        </div>
      ) : hasOwnFile && item.kind === 'DOCUMENT' ? (
        <div className="lib-preview-box lib-preview-box--doc">
          <div className="lib-preview-box__icon lib-preview-box__icon--doc">
            <LibraryIcon name="file-check" size={15} />
          </div>
          <div className="lib-preview-box__text">
            <strong>{item.file_name || 'Documento adjunto'}</strong>
            <span>
              {formatLibrarySize(item.size_bytes) || 'Documento'} · Clic para visualizar
            </span>
          </div>
        </div>
      ) : hasOwnFile && item.kind === 'IMAGE' ? (
        <div className="lib-preview-box lib-preview-box--image">
          <div className="lib-preview-box__thumb">
            <img src={libraryFileUrl(item.id)} alt="" loading="lazy" />
          </div>
          <div className="lib-preview-box__text">
            <strong>{item.file_name || 'Imagen adjunta'}</strong>
            <span>{item.body || formatLibrarySize(item.size_bytes) || 'Captura de clase'}</span>
          </div>
        </div>
      ) : (
        <p className="lib-card__excerpt">
          {item.body ? (
            <ForumRichText content={item.body} compact />
          ) : (
            isCommunity ? 'Publicación guardada de la comunidad FIUBA.' : 'Sin descripción adicional.'
          )}
        </p>
      )}

      {isCommunity && (
        <div className="lib-card__source" onClick={e => e.stopPropagation()}>
          {item.source_post ? (
            <Link to={`/foros/p/${item.source_post.id}`} className="lib-card__source-link">
              Publicación original: {item.source_post.title}
            </Link>
          ) : (
            <span className="lib-card__source-gone">
              Publicación original eliminada{item.source_title ? ` (“${item.source_title}”)` : ''}
            </span>
          )}
        </div>
      )}

      <footer className="lib-card__footer" onClick={e => e.stopPropagation()}>
        {confirming ? (
          <div className="lib-card__confirm" role="alert">
            <span>
              {isCommunity
                ? '¿Quitar de tu biblioteca?'
                : hasOwnFile
                  ? '¿Eliminar? También borra el archivo.'
                  : '¿Eliminar este material?'}
            </span>
            <div className="lib-card__confirm-btns">
              <button type="button" className="lib-btn lib-btn--ghost lib-btn--xs" onClick={onCancelDelete}>
                Cancelar
              </button>
              <button type="button" className="lib-btn lib-btn--danger lib-btn--xs" onClick={onDelete}>
                {isCommunity ? 'Quitar' : 'Eliminar'}
              </button>
            </div>
          </div>
        ) : (
          <>
            <span className="lib-card__date">{formatLibraryDate(item.created_at)}</span>
            <div className="lib-card__actions">
              <button
                type="button"
                className="lib-icon-action"
                title={hasOwnFile ? 'Visualizar archivo' : 'Ver detalle'}
                aria-label={hasOwnFile ? 'Visualizar archivo' : 'Ver detalle'}
                onClick={onOpen}
              >
                <LibraryIcon name="eye" size={14} />
              </button>
              <button
                type="button"
                className="lib-icon-action"
                title="Editar material"
                aria-label="Editar material"
                onClick={onEdit}
              >
                <LibraryIcon name="pencil" size={14} />
              </button>
              <button
                type="button"
                className="lib-icon-action lib-icon-action--danger"
                title={isCommunity ? 'Quitar de mi biblioteca' : 'Eliminar material'}
                aria-label={isCommunity ? 'Quitar de mi biblioteca' : 'Eliminar material'}
                onClick={onAskDelete}
              >
                <LibraryIcon name="trash-2" size={14} />
              </button>
            </div>
          </>
        )}
      </footer>
    </article>
  );
}

function LibraryListRow({
  item,
  confirming,
  onOpen,
  onEdit,
  onAskDelete,
  onCancelDelete,
  onDelete,
}: CardActionsProps) {
  const isCommunity = item.origin === 'COMMUNITY';
  const hasOwnFile = !isCommunity && (item.kind === 'IMAGE' || item.kind === 'DOCUMENT');
  const visual = KIND_VISUAL[item.kind];
  const snippet = item.body || item.file_name || item.url || '';

  return (
    <article
      className="lib-row"
      tabIndex={0}
      role="button"
      onClick={onOpen}
      onKeyDown={event => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          onOpen();
        }
      }}
    >
      <div className="lib-row__main">
        <div className={`lib-icon-box ${visual.iconBoxClass}`}>
          <LibraryIcon name={visual.icon} size={16} />
        </div>

        <div className="lib-row__content">
          <div className="lib-row__title-line">
            <h3 className="lib-row__title">{item.title}</h3>
            {isCommunity && (
              <span className="lib-origin-pill lib-origin-pill--community">Comunidad</span>
            )}
          </div>
          <div className="lib-row__meta">
            {item.subject && <span className="lib-row__subject">{item.subject.name}</span>}
            {item.subject && item.material_kind && <span aria-hidden="true">·</span>}
            {item.material_kind && <span>{MATERIAL_KIND_LABELS[item.material_kind]}</span>}
            {(item.subject || item.material_kind) && snippet && <span aria-hidden="true">·</span>}
            {snippet && <span className="lib-row__snippet">{snippet}</span>}
          </div>
        </div>
      </div>

      <div className="lib-row__right" onClick={e => e.stopPropagation()}>
        {confirming ? (
          <div className="lib-card__confirm-btns" role="alert">
            <button type="button" className="lib-btn lib-btn--ghost lib-btn--xs" onClick={onCancelDelete}>
              Cancelar
            </button>
            <button type="button" className="lib-btn lib-btn--danger lib-btn--xs" onClick={onDelete}>
              {isCommunity ? 'Quitar' : 'Eliminar'}
            </button>
          </div>
        ) : (
          <>
            <span className="lib-row__date">{formatLibraryDate(item.created_at)}</span>
            <div className="lib-row__actions">
              <button
                type="button"
                className="lib-icon-action"
                title={hasOwnFile ? 'Visualizar archivo' : 'Ver detalle'}
                aria-label={hasOwnFile ? 'Visualizar archivo' : 'Ver detalle'}
                onClick={onOpen}
              >
                <LibraryIcon name="eye" size={15} />
              </button>
              <button
                type="button"
                className="lib-icon-action"
                title="Editar material"
                aria-label="Editar material"
                onClick={onEdit}
              >
                <LibraryIcon name="pencil" size={15} />
              </button>
              <button
                type="button"
                className="lib-icon-action lib-icon-action--danger"
                title={isCommunity ? 'Quitar de mi biblioteca' : 'Eliminar material'}
                aria-label={isCommunity ? 'Quitar de mi biblioteca' : 'Eliminar material'}
                onClick={onAskDelete}
              >
                <LibraryIcon name="trash-2" size={15} />
              </button>
            </div>
          </>
        )}
      </div>
    </article>
  );
}
