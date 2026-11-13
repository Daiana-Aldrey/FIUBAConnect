import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import HomeIcon from '../HomeIcon';
import ConnectionActions from './ConnectionActions';
import { campusLabels, shiftLabels } from './labels';
import { connectionsApi, type ConnectionStatusDTO, type UserSearchResultDTO } from '../../api/connections';
import { fetchCareers, resolveAvatarUrl, type Career } from '../../api/profile';

const DEBOUNCE_MS = 350;
const MIN_QUERY_LENGTH = 2;
const PAGE_SIZE = 12;

interface UserSearchSectionProps {
  /** Se llama cuando se envía, cancela, acepta o rechaza una solicitud desde los resultados. */
  onRequestChanged: () => void;
}

export default function UserSearchSection({ onRequestChanged }: UserSearchSectionProps) {
  const [searchParams, setSearchParams] = useSearchParams();
  const [draft, setDraft] = useState(() => searchParams.get('q') ?? '');
  const [query, setQuery] = useState(() => (searchParams.get('q') ?? '').trim());
  const [career, setCareer] = useState(() => searchParams.get('carrera') ?? '');
  const [careers, setCareers] = useState<Career[]>([]);
  const [results, setResults] = useState<UserSearchResultDTO[]>([]);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const abortRef = useRef<AbortController | null>(null);

  const canSearch = query.length >= MIN_QUERY_LENGTH;

  useEffect(() => {
    fetchCareers().then(setCareers).catch(() => setCareers([]));
  }, []);

  // Espera a que el usuario deje de escribir antes de buscar.
  useEffect(() => {
    const trimmed = draft.trim();
    if (trimmed === query) return;
    const timer = setTimeout(() => setQuery(trimmed), DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [draft, query]);

  // Mantiene la búsqueda en la URL para poder compartirla o volver atrás.
  useEffect(() => {
    setSearchParams(previous => {
      const next = new URLSearchParams(previous);
      if (query) next.set('q', query); else next.delete('q');
      if (career) next.set('carrera', career); else next.delete('carrera');
      return next;
    }, { replace: true });
  }, [query, career, setSearchParams]);

  useEffect(() => {
    abortRef.current?.abort();
    if (!canSearch) {
      setResults([]);
      setHasMore(false);
      setError(null);
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    abortRef.current = controller;
    setLoading(true);
    setError(null);
    connectionsApi.searchUsers(query, { career: career || undefined, limit: PAGE_SIZE, signal: controller.signal })
      .then(page => {
        setResults(page.results);
        setHasMore(page.hasMore);
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return;
        setError(cause instanceof Error ? cause.message : 'No se pudo realizar la búsqueda.');
        setResults([]);
        setHasMore(false);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [query, career, canSearch]);

  async function loadMore() {
    if (loadingMore) return;
    setLoadingMore(true);
    setError(null);
    try {
      const page = await connectionsApi.searchUsers(query, {
        career: career || undefined,
        limit: PAGE_SIZE,
        offset: results.length,
      });
      setResults(previous => {
        const known = new Set(previous.map(result => result.userId));
        return [...previous, ...page.results.filter(result => !known.has(result.userId))];
      });
      setHasMore(page.hasMore);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'No se pudieron cargar más resultados.');
    } finally {
      setLoadingMore(false);
    }
  }

  function updateResultStatus(userId: number, status: ConnectionStatusDTO) {
    setResults(previous => previous.map(result => result.userId === userId
      ? {
          ...result,
          connectionStatus: status.status === 'SELF' ? result.connectionStatus : status.status,
          requestId: status.requestId,
        }
      : result));
  }

  return (
    <section className="connections-section user-search" aria-labelledby="user-search-title">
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
          onChange={event => setCareer(event.target.value)}
        >
          <option value="">Todas las carreras</option>
          {careers.map(option => (
            <option key={option.code} value={option.code}>{option.name}</option>
          ))}
        </select>
      </form>

      <div aria-live="polite">
        {!canSearch && draft.trim().length > 0 && (
          <p className="user-search__hint">Escribí al menos {MIN_QUERY_LENGTH} caracteres para buscar.</p>
        )}
        {canSearch && loading && <p className="connections-loading">Buscando estudiantes…</p>}
        {error && <div className="connections-error" role="alert">{error}</div>}
        {canSearch && !loading && !error && results.length === 0 && (
          <div className="connections-empty">
            <HomeIcon name="user" size={32} />
            <h3>No encontramos estudiantes</h3>
            <p>Probá con otro nombre o apellido{career ? ', o quitá el filtro de carrera' : ''}.</p>
          </div>
        )}
      </div>

      {canSearch && !loading && results.length > 0 && (
        <ul className="user-search__results">
          {results.map(result => {
            const avatar = resolveAvatarUrl(result.avatarUrl);
            const details = [
              result.careerName,
              result.campus ? `Sede ${campusLabels[result.campus] ?? result.campus}` : null,
              result.shift ? `Turno ${shiftLabels[result.shift] ?? result.shift}` : null,
            ].filter(Boolean).join(' · ');
            return (
              <li key={result.userId} className="user-search__card">
                <Link className="user-search__profile" to={`/perfil/${result.userId}`}>
                  <span className="user-search__avatar">
                    {avatar ? <img src={avatar} alt="" /> : result.name.charAt(0).toUpperCase()}
                  </span>
                  <span className="user-search__info">
                    <strong>{result.name}</strong>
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
                />
              </li>
            );
          })}
        </ul>
      )}

      {canSearch && !loading && hasMore && (
        <button type="button" className="btn btn--secondary user-search__more" disabled={loadingMore} onClick={loadMore}>
          {loadingMore ? 'Cargando…' : 'Ver más resultados'}
        </button>
      )}
    </section>
  );
}
