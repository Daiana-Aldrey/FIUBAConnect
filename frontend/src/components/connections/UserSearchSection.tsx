import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import UserAvatar from '../UserAvatar';
import ConnectionActions from './ConnectionActions';
import { campusLabels, shiftLabels } from './labels';
import { connectionsApi, type ConnectionStatusDTO, type UserSearchPageDTO } from '../../api/connections';
import { fetchCareers, isCareerEnabled, type Career } from '../../api/profile';
import { MIN_SEARCH_LENGTH } from '../../utils/search';

const DEBOUNCE_MS = 350;
const MIN_QUERY_LENGTH = MIN_SEARCH_LENGTH;

interface UserSearchSectionProps {
  /** Se llama cuando se envía, cancela, acepta o rechaza una solicitud desde los resultados. */
  onRequestChanged: () => void;
}

function readPage(value: string | null): number {
  const page = Number(value);
  return Number.isInteger(page) && page > 1 ? page - 1 : 0;
}

/** Números de página a mostrar: primera, última y las vecinas de la actual, con "…" entre saltos. */
function pageItems(current: number, totalPages: number): (number | 'gap')[] {
  const pages = new Set([0, totalPages - 1, current - 1, current, current + 1]);
  const sorted = [...pages].filter(page => page >= 0 && page < totalPages).sort((a, b) => a - b);
  const items: (number | 'gap')[] = [];
  sorted.forEach((page, index) => {
    if (index > 0 && page - sorted[index - 1] > 1) items.push('gap');
    items.push(page);
  });
  return items;
}

export default function UserSearchSection({ onRequestChanged }: UserSearchSectionProps) {
  const [searchParams, setSearchParams] = useSearchParams();
  const [draft, setDraft] = useState(() => searchParams.get('q') ?? '');
  const [query, setQuery] = useState(() => (searchParams.get('q') ?? '').trim());
  const [career, setCareer] = useState(() => searchParams.get('carrera') ?? '');
  const [page, setPage] = useState(() => readPage(searchParams.get('pagina')));
  const [careers, setCareers] = useState<Career[]>([]);
  const [data, setData] = useState<UserSearchPageDTO | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const sectionRef = useRef<HTMLElement>(null);

  const canSearch = query.length >= MIN_QUERY_LENGTH;

  useEffect(() => {
    fetchCareers().then(setCareers).catch(() => setCareers([]));
  }, []);

  // Espera a que el usuario deje de escribir antes de buscar; una búsqueda nueva vuelve a la primera página.
  useEffect(() => {
    const trimmed = draft.trim();
    if (trimmed === query) return;
    const timer = setTimeout(() => {
      setQuery(trimmed);
      setPage(0);
    }, DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [draft, query]);

  // Mantiene la búsqueda en la URL para poder compartirla o volver atrás.
  useEffect(() => {
    setSearchParams(previous => {
      const next = new URLSearchParams(previous);
      if (query) next.set('q', query); else next.delete('q');
      if (career) next.set('carrera', career); else next.delete('carrera');
      if (page > 0) next.set('pagina', String(page + 1)); else next.delete('pagina');
      return next;
    }, { replace: true });
  }, [query, career, page, setSearchParams]);

  useEffect(() => {
    if (!canSearch) {
      setData(null);
      setError(null);
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    setLoading(true);
    setError(null);
    connectionsApi.searchUsers(query, { career: career || undefined, page, signal: controller.signal })
      .then(setData)
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        setError(cause instanceof Error ? cause.message : 'No se pudo realizar la búsqueda.');
        setData(null);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [query, career, page, canSearch]);

  // Si la página pedida (por ejemplo, desde la URL) quedó fuera de rango, ir a la última.
  useEffect(() => {
    if (data && data.results.length === 0 && data.total > 0 && data.page >= data.totalPages) {
      setPage(data.totalPages - 1);
    }
  }, [data]);

  function goToPage(next: number) {
    setPage(next);
    sectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  function updateResultStatus(userId: number, status: ConnectionStatusDTO) {
    setData(previous => previous && {
      ...previous,
      results: previous.results.map(result => result.userId === userId
        ? {
            ...result,
            connectionStatus: status.status === 'SELF' ? result.connectionStatus : status.status,
            requestId: status.requestId,
          }
        : result),
    });
  }

  const results = data?.results ?? [];
  const suggested = data?.mode === 'SUGGESTED';
  const totalPages = data?.totalPages ?? 0;
  const firstShown = data ? data.page * data.pageSize + 1 : 0;
  const lastShown = data ? data.page * data.pageSize + results.length : 0;

  return (
    <section ref={sectionRef} className="connections-section user-search" aria-labelledby="user-search-title">
      <h2 id="user-search-title" className="connections-section-title">
        <HomeIcon name="search" size={20} />
        Buscar estudiantes
      </h2>

      <form
        className="user-search__form"
        role="search"
        onSubmit={event => {
          event.preventDefault();
          setQuery(draft.trim());
          setPage(0);
        }}
      >
        <label className="user-search__input-wrapper">
          <span className="user-search__icon" aria-hidden="true"><HomeIcon name="search" size={18} /></span>
          <input
            className="user-search__input"
            type="search"
            aria-label="Buscar estudiantes por nombre o apellido"
            placeholder="Buscá por nombre o apellido"
            value={draft}
            maxLength={80}
            onChange={event => setDraft(event.target.value)}
          />
        </label>
        <select
          className="user-search__career"
          aria-label="Filtrar por carrera"
          value={career}
          onChange={event => {
            setCareer(event.target.value);
            setPage(0);
          }}
        >
          <option value="">Todas las carreras</option>
          {careers.map(option => {
            const enabled = isCareerEnabled(option);
            return (
              <option key={option.code} value={option.code} disabled={!enabled}>
                {enabled ? option.name : `${option.name} (próximamente)`}
              </option>
            );
          })}
        </select>
      </form>

      <div aria-live="polite">
        {!canSearch && draft.trim().length > 0 && (
          <p className="user-search__hint">Escribí al menos {MIN_QUERY_LENGTH} caracteres para buscar.</p>
        )}
        {canSearch && loading && <p className="connections-loading">Buscando estudiantes…</p>}
        {error && <div className="connections-error" role="alert">{error}</div>}
        {canSearch && !loading && data && suggested && (
          <div className="user-search__notice">
            <strong>No encontramos estudiantes que coincidan con “{query}”{career ? ' en esa carrera' : ''}.</strong>
            {results.length > 0
              ? <span>Te sugerimos estos perfiles, ordenados por afinidad con vos.</span>
              : <span>Probá con otro nombre o apellido{career ? ', o quitá el filtro de carrera' : ''}.</span>}
          </div>
        )}
        {canSearch && !loading && data && !suggested && results.length > 0 && (
          <p className="user-search__summary">
            {data.total === 1 ? '1 estudiante encontrado' : `${data.total} estudiantes encontrados`}
            {totalPages > 1 && ` · mostrando ${firstShown}–${lastShown}`}
          </p>
        )}
      </div>

      {canSearch && !loading && results.length > 0 && (
        <ul className="user-search__list">
          {results.map(result => {
            const details = [
              result.careerName,
              result.campus ? `Sede ${campusLabels[result.campus] ?? result.campus}` : null,
              result.shift ? `Turno ${shiftLabels[result.shift] ?? result.shift}` : null,
            ].filter(Boolean).join(' · ');
            return (
              <li key={result.userId} className="user-search__row">
                <Link className="user-search__profile" to={`/perfil/${result.userId}`}>
                  <UserAvatar
                    as="span"
                    className="user-search__avatar"
                    name={result.name}
                    avatarUrl={result.avatarUrl}
                    fallbackMode="single"
                  />
                  <span className="user-search__info">
                    <span className="user-search__name-line">
                      <strong>{result.name}</strong>
                      {result.connectionStatus === 'CONNECTED' && (
                        <span className="connection-actions__status connection-actions__status--connected">Conectados</span>
                      )}
                      {result.matchReason && (
                        <span className="user-search__reason">
                          <HomeIcon name="sparkle" size={12} />
                          {result.matchReason}
                        </span>
                      )}
                    </span>
                    {details && <span className="user-search__details">{details}</span>}
                  </span>
                </Link>
                <ConnectionActions
                  userId={result.userId}
                  status={{
                    status: result.connectionStatus,
                    requestId: result.requestId,
                    requestStatus: null,
                    requestCreatedAt: null,
                  }}
                  onStatusChange={status => updateResultStatus(result.userId, status)}
                  onChanged={onRequestChanged}
                  showConnectedLabel={false}
                  userName={result.name}
                />
              </li>
            );
          })}
        </ul>
      )}

      {canSearch && !loading && data && totalPages > 1 && (
        <nav className="user-search__pagination" aria-label="Páginas de resultados">
          <button
            type="button"
            className="user-search__page-button"
            disabled={data.page === 0}
            onClick={() => goToPage(data.page - 1)}
          >
            ‹ Anterior
          </button>
          {pageItems(data.page, totalPages).map((item, index) => item === 'gap'
            ? <span key={`gap-${index}`} className="user-search__page-gap">…</span>
            : (
              <button
                key={item}
                type="button"
                className={`user-search__page-button${item === data.page ? ' user-search__page-button--active' : ''}`}
                aria-current={item === data.page ? 'page' : undefined}
                onClick={() => goToPage(item)}
              >
                {item + 1}
              </button>
            ))}
          <button
            type="button"
            className="user-search__page-button"
            disabled={data.page >= totalPages - 1}
            onClick={() => goToPage(data.page + 1)}
          >
            Siguiente ›
          </button>
        </nav>
      )}
    </section>
  );
}
