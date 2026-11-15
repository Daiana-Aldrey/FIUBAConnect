import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import SubjectSelect, { type SubjectOption } from '../components/SubjectSelect';
import LibraryItemForm from '../components/library/LibraryItemForm';
import LibraryKindIcon from '../components/library/LibraryKindIcon';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import {
  KIND_LABELS, MATERIAL_KIND_LABELS, ORIGIN_LABELS, deleteLibraryItem, libraryFileUrl, listLibraryItems,
  type LibraryFilters, type LibraryItem, type LibraryItemKind, type LibraryItemOrigin, type LibraryPage as LibraryPageData, type MaterialKind,
} from '../api/library';
import '../styles/home.css';
import '../styles/foros.css';
import '../styles/library.css';

const ORIGIN_FILTERS: (LibraryItemOrigin | '')[] = ['', 'OWN', 'COMMUNITY'];
const KIND_FILTERS: (LibraryItemKind | '')[] = ['', 'NOTE', 'LINK', 'IMAGE', 'DOCUMENT'];

const formatDate = (iso: string) =>
  new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(iso));

const formatSize = (bytes: number | null) =>
  bytes == null ? '' : bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} MB`;

export default function LibraryPage() {
  const [filters, setFilters] = useState<Required<Omit<LibraryFilters, 'page'>>>({
    q: '', origin: '', kind: '', subject_code: '', material_kind: '', sort: 'recent',
  });
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<LibraryPageData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [subjects, setSubjects] = useState<SubjectOption[]>([]);
  const [editing, setEditing] = useState<LibraryItem | null | undefined>(undefined);
  const [confirmId, setConfirmId] = useState<number | null>(null);
  const [toast, setToast] = useAutoDismiss<string>('', 2600);

  useEffect(() => {
    fetch('/api/forums/subjects', { credentials: 'include' })
      .then(res => (res.ok ? res.json() : []))
      .then((list: { code: string; name: string }[]) =>
        setSubjects(list.map(s => ({ id: s.code, name: s.name, detail: s.code }))
          .sort((a, b) => a.name.localeCompare(b.name, 'es'))))
      .catch(() => setSubjects([]));
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setFilters(prev => (prev.q === search ? prev : { ...prev, q: search }));
      setPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [search]);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    listLibraryItems({ ...filters, page })
      .then(setData)
      .catch(() => setError('No se pudo cargar tu biblioteca. Intentá nuevamente.'))
      .finally(() => setLoading(false));
  }, [filters, page]);

  useEffect(() => { load(); }, [load]);

  function updateFilter<K extends keyof typeof filters>(key: K, value: (typeof filters)[K]) {
    setFilters(prev => ({ ...prev, [key]: value }));
    setPage(0);
  }

  async function remove(item: LibraryItem) {
    try {
      await deleteLibraryItem(item.id);
      setConfirmId(null);
      setToast(item.origin === 'COMMUNITY' ? 'Quitado de tu biblioteca. La publicación sigue en el foro.' : 'Elemento eliminado.');
      if (data && data.items.length === 1 && page > 0) setPage(page - 1);
      else load();
    } catch {
      setToast('No se pudo eliminar. Intentá nuevamente.');
    }
  }

  const totalItems = data ? Object.values(data.origin_counts).reduce((sum, n) => sum + n, 0) : 0;
  const hasFilters = Boolean(filters.q || filters.origin || filters.kind || filters.subject_code || filters.material_kind);

  return (
    <main className="home-page lib-page">
      {editing !== undefined && (
        <LibraryItemForm item={editing} subjects={subjects}
          onClose={() => setEditing(undefined)}
          onSaved={(_, created) => {
            setEditing(undefined);
            setToast(created ? 'Guardado en tu biblioteca.' : 'Cambios guardados.');
            if (created) { setFilters(prev => ({ ...prev, sort: 'recent' })); setPage(0); }
            load();
          }} />
      )}

      <header className="lib-head">
        <div>
          <p className="home-eyebrow">Espacio personal</p>
          <h1>Mi biblioteca</h1>
          <p className="lib-sub">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
              <rect x="5" y="11" width="14" height="10" rx="2" /><path d="M8 11V7a4 4 0 0 1 8 0v4" />
            </svg>
            Solo vos podés ver lo que guardás acá.
          </p>
        </div>
        <button type="button" className="lib-btn lib-btn--primary" onClick={() => setEditing(null)}>
          <HomeIcon name="plus" size={16} /> Agregar a mi biblioteca
        </button>
      </header>

      <section className="lib-toolbar" aria-label="Buscar y filtrar">
        <div className="lib-toolbar__row">
          <label className="lib-search">
            <HomeIcon name="search" size={16} />
            <input type="search" value={search} placeholder="Buscar por título o contenido" aria-label="Buscar"
              onChange={event => setSearch(event.target.value)} />
          </label>
          <div className="lib-toolbar__subject">
            <SubjectSelect id="lib-filter-subject" value={filters.subject_code} subjects={subjects}
              placeholder="Todas las materias" onChange={value => updateFilter('subject_code', value)} />
          </div>
          <select className="foros-select lib-sort" aria-label="Ordenar" value={filters.sort}
            onChange={event => updateFilter('sort', event.target.value as typeof filters.sort)}>
            <option value="recent">Más recientes</option>
            <option value="old">Más antiguos</option>
            <option value="az">Título A–Z</option>
          </select>
        </div>
        <div className="lib-toolbar__row">
          <span className="lib-row-label">Origen</span>
          <div className="lib-chips" role="group" aria-label="Origen">
            {ORIGIN_FILTERS.map(origin => (
              <button key={origin || 'ALL'} type="button" className="lib-chip" aria-pressed={filters.origin === origin}
                onClick={() => updateFilter('origin', origin)}>
                {origin ? ORIGIN_LABELS[origin] : 'Todo'}
                <span className="lib-chip__count">{origin ? data?.origin_counts[origin] ?? 0 : totalItems}</span>
              </button>
            ))}
          </div>
        </div>
        <div className="lib-toolbar__row">
          <span className="lib-row-label">Tipo</span>
          <div className="lib-chips" role="group" aria-label="Tipo">
            {KIND_FILTERS.map(kind => (
              <button key={kind || 'ALL'} type="button" className="lib-chip" aria-pressed={filters.kind === kind}
                onClick={() => updateFilter('kind', kind)}>
                {kind ? KIND_LABELS[kind] : 'Todo'}
                <span className="lib-chip__count">{kind ? data?.counts[kind] ?? 0 : totalItems}</span>
              </button>
            ))}
          </div>
        </div>
        <div className="lib-toolbar__row">
          <span className="lib-row-label">Clasificación</span>
          <div className="lib-chips" role="group" aria-label="Clasificación">
            {(Object.keys(MATERIAL_KIND_LABELS) as MaterialKind[]).map(value => (
              <button key={value} type="button" className="lib-chip lib-chip--tag" aria-pressed={filters.material_kind === value}
                onClick={() => updateFilter('material_kind', filters.material_kind === value ? '' : value)}>
                {MATERIAL_KIND_LABELS[value]}
              </button>
            ))}
          </div>
        </div>
      </section>

      {toast && <p className="inline-success-message lib-toast" role="status">{toast}</p>}

      {error ? (
        <div className="lib-empty">
          <p>{error}</p>
          <button type="button" className="lib-btn" onClick={load}>Reintentar</button>
        </div>
      ) : loading && !data ? (
        <p className="lib-count">Cargando tu biblioteca…</p>
      ) : data && data.items.length === 0 ? (
        <div className="lib-empty">
          {hasFilters ? (
            <p>No hay elementos que coincidan. Probá con otra búsqueda o quitá los filtros.</p>
          ) : (
            <>
              <span className="home-icon-tile home-icon-tile--green"><HomeIcon name="bookmark" size={20} /></span>
              <h2>Tu biblioteca está vacía</h2>
              <p>Agregá notas, enlaces, imágenes o documentos, o guardá publicaciones del foro con el botón “Guardar en mi biblioteca”.</p>
            </>
          )}
        </div>
      ) : data && (
        <>
          <p className="lib-count" aria-live="polite">
            {data.total_elements} {data.total_elements === 1 ? 'elemento' : 'elementos'}
            {hasFilters ? ` de ${totalItems}` : ''}
          </p>
          <div className="lib-grid" aria-busy={loading}>
            {data.items.map(item => (
              <LibraryCard key={item.id} item={item}
                confirming={confirmId === item.id}
                onEdit={() => setEditing(item)}
                onAskDelete={() => setConfirmId(item.id)}
                onCancelDelete={() => setConfirmId(null)}
                onDelete={() => remove(item)} />
            ))}
          </div>
          {data.total_pages > 1 && (
            <footer className="foros-pagination lib-pagination">
              <button type="button" className="lib-btn" disabled={page === 0} onClick={() => setPage(page - 1)}>Anterior</button>
              <span>Página {page + 1} de {data.total_pages}</span>
              <button type="button" className="lib-btn" disabled={page + 1 >= data.total_pages} onClick={() => setPage(page + 1)}>Siguiente</button>
            </footer>
          )}
        </>
      )}
    </main>
  );
}

function LibraryCard({ item, confirming, onEdit, onAskDelete, onCancelDelete, onDelete }: {
  item: LibraryItem;
  confirming: boolean;
  onEdit: () => void;
  onAskDelete: () => void;
  onCancelDelete: () => void;
  onDelete: () => void;
}) {
  const isCommunity = item.origin === 'COMMUNITY';
  const hasFile = !isCommunity && (item.kind === 'IMAGE' || item.kind === 'DOCUMENT');
  const removeLabel = isCommunity ? 'Quitar' : 'Eliminar';

  return (
    <article className="lib-card">
      {hasFile && item.kind === 'IMAGE' ? (
        <a className="lib-card__thumb lib-card__thumb--image" href={libraryFileUrl(item.id)} target="_blank" rel="noopener noreferrer">
          <img src={libraryFileUrl(item.id)} alt="" loading="lazy" />
        </a>
      ) : (
        <div className="lib-card__thumb"><LibraryKindIcon kind={item.kind} size={34} /></div>
      )}

      <div className="lib-card__body">
        <p className="lib-card__kind">{KIND_LABELS[item.kind]} · {formatDate(item.created_at)}</p>
        <h3>{item.title}</h3>
        {item.kind === 'NOTE' && item.body && <NotePreview text={item.body} />}

        {item.kind === 'LINK' && item.url && (
          <a className="lib-card__meta lib-card__link" href={item.url} target="_blank" rel="noopener noreferrer">{item.url}</a>
        )}
        {hasFile && (
          <a className="lib-card__meta lib-card__link" href={libraryFileUrl(item.id)} target="_blank" rel="noopener noreferrer">
            {item.file_name} · {formatSize(item.size_bytes)}
          </a>
        )}
        {item.kind === 'DOCUMENT' && item.body && <p className="lib-card__meta">{item.body}</p>}
        {item.kind === 'LINK' && item.body && <p className="lib-card__meta">{item.body}</p>}
        {isCommunity && (
          item.source_post ? (
            <p className="lib-card__origin">
              Publicación original:{' '}
              <Link to={`/foros/p/${item.source_post.id}`}>
                {item.source_post.subject_name ? `${item.source_post.title} · ${item.source_post.subject_name}` : item.source_post.title}
              </Link>
            </p>
          ) : (
            <p className="lib-card__origin lib-card__origin--gone">
              El autor eliminó la publicación original{item.source_title ? ` (“${item.source_title}”)` : ''}.
            </p>
          )
        )}

        <div className="lib-card__labels">
          <span className={`lib-label lib-label--origin${isCommunity ? ' lib-label--community' : ''}`}>{ORIGIN_LABELS[item.origin]}</span>
          {item.subject && <span className="lib-label lib-label--subject">{item.subject.name}</span>}
          {item.material_kind && <span className="lib-label">{MATERIAL_KIND_LABELS[item.material_kind]}</span>}
        </div>
      </div>

      <footer className="lib-card__foot">
        {confirming ? (
          <>
            <p className="lib-card__confirm" role="alert">
              {isCommunity ? '¿Quitar de tu biblioteca?' : '¿Eliminar este elemento?'}
              <small>
                {isCommunity ? 'La publicación sigue en el foro para todos.'
                  : hasFile ? 'También se borra el archivo que subiste.' : 'No se puede deshacer.'}
              </small>
            </p>
            <button type="button" className="lib-btn lib-btn--sm" onClick={onCancelDelete}>Cancelar</button>
            <button type="button" className="lib-btn lib-btn--sm lib-btn--danger" onClick={onDelete}>{removeLabel}</button>
          </>
        ) : (
          <>
            <button type="button" className="lib-btn lib-btn--sm" onClick={onEdit}>
              <HomeIcon name="edit" size={14} /> Editar
            </button>
            <button type="button" className="lib-btn lib-btn--sm" onClick={onAskDelete}>
              <HomeIcon name="trash" size={14} /> {removeLabel}
            </button>
          </>
        )}
      </footer>
    </article>
  );
}

function NotePreview({ text }: { text: string }) {
  const box = useRef<HTMLParagraphElement>(null);
  const [expanded, setExpanded] = useState(false);
  const [overflows, setOverflows] = useState(false);

  useLayoutEffect(() => {
    const element = box.current;
    if (!element || expanded) return;
    const check = () => setOverflows(element.scrollHeight > element.clientHeight + 1);
    check();
    window.addEventListener('resize', check);
    return () => window.removeEventListener('resize', check);
  }, [text, expanded]);

  return (
    <div className="lib-note">
      <p ref={box} className={`lib-note__text${expanded ? ' lib-note__text--open' : ''}`}>{text}</p>
      {(overflows || expanded) && (
        <button type="button" className="lib-note__toggle" aria-expanded={expanded}
          onClick={() => setExpanded(!expanded)}>
          {expanded ? 'Ver menos' : 'Ver más'}
        </button>
      )}
    </div>
  );
}
