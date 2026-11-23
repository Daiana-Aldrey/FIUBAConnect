import { type CSSProperties, useEffect, useMemo, useState } from 'react';
import { fetchOpportunities, type AgendaEvent, type OpportunityCategory } from '../../api/agenda';
import { HomeIcon } from '../Icons';
import { MIN_SEARCH_LENGTH, isQueryTooShort } from '../../utils/search';

const categories: { value: OpportunityCategory | null; label: string }[] = [
  { value: null, label: 'Todas' },
  { value: 'CHARLAS', label: 'Charlas' },
  { value: 'TALLERES', label: 'Talleres' },
  { value: 'ACTIVIDADES', label: 'Actividades' },
];
const badgeLabels: Record<string, string> = { CHARLAS: 'Charla', TALLERES: 'Taller', ACTIVIDADES: 'Actividad' };
const monthFormatter = new Intl.DateTimeFormat('es-AR', { month: 'long', year: 'numeric' });
const weekdayFormatter = new Intl.DateTimeFormat('es-AR', { weekday: 'short' });
const shortMonthFormatter = new Intl.DateTimeFormat('es-AR', { month: 'short' });
const rangeFormatter = new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short' });
const SEARCH_DELAY_MS = 300;

function dateOnly(value: string) { return new Date(`${value}T00:00:00`); }
function shortLabel(formatter: Intl.DateTimeFormat, date: Date) { return formatter.format(date).replace('.', ''); }
function timeLabel(event: AgendaEvent) {
  return event.startTime && event.endTime ? `${event.startTime.slice(0, 5)} – ${event.endTime.slice(0, 5)}` : 'Todo el día';
}

interface Props {
  /** Ids de eventos académicos que el usuario ya sumó a su agenda. */
  savedIds: Set<number>;
  onToggleAgenda: (event: AgendaEvent) => void;
  onOpen: (event: AgendaEvent) => void;
}

/** Listado cronológico de charlas, talleres y actividades activas, con búsqueda y filtro. */
export default function OpportunitiesView({ savedIds, onToggleAgenda, onOpen }: Props) {
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<OpportunityCategory | null>(null);
  const [events, setEvents] = useState<AgendaEvent[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  const trimmedQuery = query.trim();
  const searchTooShort = isQueryTooShort(trimmedQuery);

  useEffect(() => {
    if (searchTooShort) {
      setEvents([]);
      setError(false);
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    setLoading(true);
    // Espera a que el usuario deje de tipear antes de consultar
    const timer = window.setTimeout(() => {
      fetchOpportunities(trimmedQuery, category, controller.signal)
        .then(result => { setEvents(result); setError(false); })
        .catch(reason => { if (!controller.signal.aborted) { setEvents([]); setError(true); console.error(reason); } })
        .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    }, trimmedQuery ? SEARCH_DELAY_MS : 0);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [trimmedQuery, category, searchTooShort]);

  const groups = useMemo(() => {
    const byMonth = new Map<string, AgendaEvent[]>();
    for (const event of events) {
      const key = event.startDate.slice(0, 7);
      byMonth.set(key, [...(byMonth.get(key) ?? []), event]);
    }
    return [...byMonth.entries()];
  }, [events]);

  const hasFilters = query.trim() !== '' || category !== null;
  const clearFilters = () => { setQuery(''); setCategory(null); };

  return (
    <section className="panel opportunities" aria-labelledby="opportunities-title">
      <h2 id="opportunities-title" className="visually-hidden">Eventos y oportunidades</h2>
      <div className="opportunities__filters">
        <label className="opportunities__search">
          <HomeIcon name="search" size={16} />
          <span className="visually-hidden">Buscar eventos por palabra clave</span>
          <input type="search" placeholder="Buscar por título, tema o lugar…" value={query} onChange={event => setQuery(event.target.value)} />
          {query && <button type="button" aria-label="Borrar búsqueda" onClick={() => setQuery('')}><HomeIcon name="close" size={14} /></button>}
        </label>
        <div className="opportunities__chips" role="group" aria-label="Filtrar por categoría">
          {categories.map(option => (
            <button key={option.label} type="button" className="opportunities__chip" aria-pressed={category === option.value} onClick={() => setCategory(option.value)}>{option.label}</button>
          ))}
        </div>
      </div>

      {error ? <p className="opportunities__error" role="alert">No se pudieron cargar los eventos. Intentá de nuevo más tarde.</p>
        : loading && events.length === 0 ? <p className="agenda-status">Cargando eventos…</p>
        : events.length === 0 ? (
          <div className="opportunities__empty" role="status">
            <HomeIcon name="calendar" size={30} />
            <strong>
              {searchTooShort
                ? `Escribí al menos ${MIN_SEARCH_LENGTH} caracteres para buscar`
                : 'No se encontraron resultados'}
            </strong>
            <p>
              {searchTooShort
                ? `Ingresá al menos ${MIN_SEARCH_LENGTH} letras para buscar eventos por título, tema o lugar.`
                : hasFilters
                  ? 'No hay eventos ni oportunidades académicas que coincidan con tu búsqueda o filtro.'
                  : 'Por ahora no hay eventos ni oportunidades académicas activas.'}
            </p>
            {hasFilters && <button type="button" className="agenda-link-button" onClick={clearFilters}>Limpiar filtros</button>}
          </div>
        ) : (
          <>
            <p className="opportunities__count" aria-live="polite">{events.length} {events.length === 1 ? 'resultado' : 'resultados'} · ordenados por fecha</p>
            {groups.map(([month, items]) => (
              <section key={month} className="opportunities__month">
                <h3>{monthFormatter.format(dateOnly(`${month}-01`))}</h3>
                {items.map(event => {
                  const start = dateOnly(event.startDate);
                  const saved = savedIds.has(event.id);
                  return (
                    <article key={event.id} className="opportunity-card" style={{ '--card-color': event.color } as CSSProperties}>
                      <div className="opportunity-card__date" aria-hidden="true">
                        <small>{shortLabel(weekdayFormatter, start)}</small><strong>{start.getDate()}</strong><small>{shortLabel(shortMonthFormatter, start)}</small>
                      </div>
                      <div className="opportunity-card__body">
                        <div className="opportunity-card__title">
                          <button type="button" onClick={() => onOpen(event)}>{event.title}</button>
                          <span className="opportunity-card__badge">{badgeLabels[event.category] ?? event.category}</span>
                        </div>
                        <div className="opportunity-card__meta">
                          {event.startDate !== event.endDate && <span><HomeIcon name="calendar" size={13} />{rangeFormatter.format(start)} – {rangeFormatter.format(dateOnly(event.endDate))}</span>}
                          <span><HomeIcon name="clock" size={13} />{timeLabel(event)}</span>
                          <span><HomeIcon name="map-pin" size={13} />{event.location}</span>
                        </div>
                        {event.description && <p>{event.description}</p>}
                      </div>
                      <button type="button" className={`opportunity-card__add${saved ? ' opportunity-card__add--saved' : ''}`} aria-label={saved ? `Quitar ${event.title} de mi agenda` : `Agregar ${event.title} a mi agenda`} onClick={() => onToggleAgenda(event)}>
                        {saved ? '✓ En mi agenda' : <><HomeIcon name="plus" size={13} /> Agregar a mi agenda</>}
                      </button>
                    </article>
                  );
                })}
              </section>
            ))}
          </>
        )}
    </section>
  );
}
