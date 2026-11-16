import PageHeading from '../components/PageHeading';
import { type CSSProperties, FormEvent, useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { addAgendaEvent, deleteAgendaEvent, fetchAcademicEvents, fetchAgenda, updateAgendaEvent, type AgendaEvent } from '../api/agenda';
import { HomeIcon } from '../components/Icons';
import OpportunitiesView from '../components/agenda/OpportunitiesView';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import { useNotifications } from '../features/notifications/NotificationsProvider';
import '../styles/agenda.css';

type View = 'institutional' | 'mine';
type PageView = 'calendar' | 'opportunities';
const monthFormatter = new Intl.DateTimeFormat('es-AR', { month: 'long', year: 'numeric' });
const dateFormatter = new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short', year: 'numeric' });
const dayFormatter = new Intl.DateTimeFormat('es-AR', { weekday: 'long', day: 'numeric', month: 'long' });
const categories = ['RECORDATORIO', 'EXAMEN', 'ENTREGA', 'DEFENSA'];

function dateOnly(value: string) { return new Date(`${value}T00:00:00`); }
function isoDate(value: Date) { return value.toISOString().slice(0, 10); }
function overlaps(event: AgendaEvent, date: string) { return event.startDate <= date && event.endDate >= date; }
function timeLabel(event: AgendaEvent) { return event.startTime && event.endTime ? `${event.startTime.slice(0, 5)} – ${event.endTime.slice(0, 5)}` : 'Todo el día'; }

export default function AgendaPage() {
  const today = new Date();
  const [active, setActive] = useState(new Date(today.getFullYear(), today.getMonth(), 1));
  const [academic, setAcademic] = useState<AgendaEvent[]>([]);
  const [mine, setMine] = useState<AgendaEvent[]>([]);
  const [searchParams] = useSearchParams();
  const { refresh: refreshNotifications } = useNotifications();
  const [pageView, setPageView] = useState<PageView>(() =>
    searchParams.get('tab') === 'opportunities' || searchParams.get('view') === 'opportunities'
      ? 'opportunities'
      : 'calendar',
  );
  const [view, setView] = useState<View>(() => (searchParams.get('view') === 'mine' ? 'mine' : 'institutional'));

  useEffect(() => {
    const qTab = searchParams.get('tab');
    const qView = searchParams.get('view');
    if (qTab === 'opportunities' || qView === 'opportunities') {
      setPageView('opportunities');
    } else if (qTab === 'calendar') {
      setPageView('calendar');
    }
    if (qView === 'mine' || qView === 'institutional') {
      setView(qView);
    }
  }, [searchParams]);
  const [selectedDate, setSelectedDate] = useState<string | null>(null);
  const [hidden, setHidden] = useState<Set<string>>(new Set());
  const [modal, setModal] = useState<AgendaEvent | 'personal' | null>(null);
  const [editingEvent, setEditingEvent] = useState<AgendaEvent | null>(null);
  const [eventToDelete, setEventToDelete] = useState<AgendaEvent | null>(null);
  const [message, setMessage] = useAutoDismiss<{ text: string; error?: boolean } | null>(null);
  const [loading, setLoading] = useState(true);

  const load = async () => {
    setLoading(true);
    const [academicResult, agendaResult] = await Promise.allSettled([
      fetchAcademicEvents(active.getFullYear()), fetchAgenda(),
    ]);
    if (academicResult.status === 'fulfilled') {
      setAcademic(academicResult.value);
    } else {
      setMessage({ text: 'No se pudieron cargar los eventos académicos.', error: true });
    }
    if (agendaResult.status === 'fulfilled') {
      setMine(agendaResult.value);
      // Cargar la agenda puede generar recordatorios: se reconsulta el contador compartido.
      refreshNotifications();
    } else {
      setMessage({ text: 'No se pudo cargar tu agenda personal.', error: true });
    }
    setLoading(false);
  };
  useEffect(() => { void load(); }, [active.getFullYear()]);

  // Cada solapa muestra su agenda en el calendario y en el panel lateral
  const calendarEvents = view === 'mine' ? mine : academic;
  // Panel lateral: eventos del día elegido, o del mes si no se eligió ninguno
  const filtered = useMemo(() => {
    const month = isoDate(active).slice(0, 7);
    // En un día, primero los de todo el día y después por hora de inicio
    return selectedDate
      ? calendarEvents.filter(event => overlaps(event, selectedDate)).sort((a, b) => (a.startTime ?? '').localeCompare(b.startTime ?? ''))
      : calendarEvents.filter(event => event.startDate.slice(0, 7) <= month && event.endDate.slice(0, 7) >= month);
  }, [active, calendarEvents, selectedDate]);

  const days = useMemo(() => {
    const first = new Date(active.getFullYear(), active.getMonth(), 1);
    const start = new Date(first);
    start.setDate(1 - ((first.getDay() + 6) % 7));
    return Array.from({ length: 42 }, (_, index) => {
      const date = new Date(start);
      date.setDate(start.getDate() + index);
      return date;
    });
  }, [active]);

  const toggleHidden = (id: string) => setHidden(current => {
    const next = new Set(current); next.has(id) ? next.delete(id) : next.add(id); return next;
  });
  const academicAgendaIds = useMemo(
    () => new Set(mine.flatMap(event => event.academicEventId === null ? [] : [event.academicEventId])),
    [mine],
  );
  const goToEvent = (event: AgendaEvent) => {
    setActive(new Date(`${event.startDate}T00:00:00`));
    setModal(event);
  };
  const closeModal = () => { setModal(null); setEditingEvent(null); };
  const showMessage = (text: string, error = false) => {
    setMessage({ text, error });
  };
  const toggleAcademicEvent = (event: AgendaEvent) => {
    if (academicAgendaIds.has(event.id)) {
      const saved = mine.find(item => item.academicEventId === event.id);
      if (saved) void deleteAgendaEvent(saved.id).then(() => { showMessage('Evento quitado de tu agenda.'); return load(); }).catch(error => showMessage(error.message, true));
    } else {
      void addAgendaEvent({ academicEventId: event.id }).then(() => { showMessage('Evento agregado a tu agenda.'); return load(); }).catch(error => showMessage(error.message, true));
    }
  };
  const deleteEvent = (event: AgendaEvent) => {
    void deleteAgendaEvent(event.id).then(() => { showMessage('Evento eliminado.'); return load(); }).catch(error => showMessage(error.message, true));
  };

  return (
    <div className="agenda-page">
      {message && (
        message.error ? (
          <p className="inline-error-message" role="alert" style={{ marginBottom: 16 }}>{message.text}</p>
        ) : (
          <div className="toast-notification toast-notification--success" role="status">{message.text}</div>
        )
      )}
      <header className="agenda-heading">
        <div><PageHeading eyebrow="Organizá tu cursada" title="Agenda" description="Consultá las fechas académicas, charlas, talleres y actividades, y sumá tus propios recordatorios." /></div>
        <button className="btn btn--primary" type="button" onClick={() => setModal('personal')}><HomeIcon name="plus" size={16} /> Evento personal</button>
      </header>
      <div className="agenda-tabs agenda-view-switch" role="tablist" aria-label="Vista de la agenda">
        <button type="button" role="tab" aria-selected={pageView === 'calendar'} onClick={() => setPageView('calendar')}>Calendario</button>
        <button type="button" role="tab" aria-selected={pageView === 'opportunities'} onClick={() => setPageView('opportunities')}>Eventos y oportunidades</button>
      </div>
      {pageView === 'opportunities' ? <OpportunitiesView savedIds={academicAgendaIds} onToggleAgenda={toggleAcademicEvent} onOpen={setModal} /> : <div className="agenda-layout">
        <section className="agenda-calendar panel">
          <header className="agenda-calendar__header">
            <button className="agenda-round-button" type="button" aria-label="Mes anterior" onClick={() => { setSelectedDate(null); setActive(new Date(active.getFullYear(), active.getMonth() - 1, 1)); }}><HomeIcon name="chevron-left" size={16} /></button>
            <h2>{monthFormatter.format(active)}</h2>
            <button className="agenda-round-button" type="button" aria-label="Mes siguiente" onClick={() => { setSelectedDate(null); setActive(new Date(active.getFullYear(), active.getMonth() + 1, 1)); }}><HomeIcon name="chevron" size={16} /></button>
          </header>
          <div className="agenda-weekdays">{['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'].map(day => <span key={day}>{day}</span>)}</div>
          <div className="agenda-grid">
            {days.map(day => {
              const value = isoDate(day);
              const dayEvents = calendarEvents.filter(event => {
                const identity = `${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`;
                return overlaps(event, value) && !hidden.has(identity);
              });
              return <button key={value} type="button" className={`agenda-day${day.getMonth() !== active.getMonth() ? ' agenda-day--muted' : ''}${selectedDate === value ? ' agenda-day--selected' : ''}`} onClick={() => setSelectedDate(selectedDate === value ? null : value)}>
                <span>{day.getDate()}</span>
                <div className="agenda-day__events">
                  {dayEvents.slice(0, 2).map(event => <i key={`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`} className="agenda-chip" style={{ '--chip-color': event.color } as CSSProperties} title={event.title}>{event.startTime && `${event.startTime.slice(0, 5)} `}{event.title}</i>)}
                  {dayEvents.length > 2 && <i className="agenda-chip-more" title={`${dayEvents.length - 2} eventos más`}>•••</i>}
                </div>
              </button>;
            })}
          </div>
          {loading && <p className="agenda-status">Cargando eventos…</p>}
        </section>
        <aside className="agenda-sidebar panel">
          <div className="agenda-tabs" role="tablist" aria-label="Agenda">
            <button type="button" role="tab" aria-selected={view === 'institutional'} onClick={() => setView('institutional')}>Agenda institucional</button>
            <button type="button" role="tab" aria-selected={view === 'mine'} onClick={() => setView('mine')}>Mi agenda</button>
          </div>
          <div className="agenda-sidebar__header"><div><p className="home-eyebrow">{selectedDate ? 'Eventos del día' : 'Eventos del mes'}</p><h2>{selectedDate ? dayFormatter.format(dateOnly(selectedDate)) : monthFormatter.format(active)}</h2></div>{selectedDate && <button type="button" className="agenda-link-button" onClick={() => setSelectedDate(null)}>Ver todo el mes</button>}</div>
          <div className="agenda-events">
            {filtered.length === 0 && !loading ? <p className="agenda-empty">No hay eventos para esta vista.</p> : filtered.map(event => <article className="agenda-event-card" key={`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`} style={{ borderLeftColor: event.color }}>
              <button type="button" className="agenda-event-card__body" onClick={() => goToEvent(event)}><strong>{event.title}</strong><span>{dateFormatter.format(dateOnly(event.startDate))} — {dateFormatter.format(dateOnly(event.endDate))}</span><span>{timeLabel(event)}</span></button>
              <div className="agenda-event-card__actions">
                {view !== 'mine' && <button type="button" className="agenda-event-action" aria-label={academicAgendaIds.has(event.id) ? `Quitar ${event.title} de mi agenda` : `Agregar ${event.title}`} onClick={() => toggleAcademicEvent(event)}>{academicAgendaIds.has(event.id) ? '−' : <HomeIcon name="plus" size={15} />}</button>}
                <button type="button" className="agenda-event-action" aria-pressed={hidden.has(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`)} aria-label={`${hidden.has(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`) ? 'Mostrar' : 'Ocultar'} ${event.title}`} onClick={() => toggleHidden(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`)}><HomeIcon name={hidden.has(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`) ? 'eye-off' : 'eye'} size={15} /></button>
                {view === 'mine' && event.academicEventId == null && <button type="button" className="agenda-event-action" aria-label={`Editar ${event.title}`} onClick={clickEvent => { clickEvent.stopPropagation(); setEditingEvent(event); setModal(event); }}><HomeIcon name="edit" size={15} /></button>}
                {view === 'mine' && <button type="button" aria-label={`Eliminar ${event.title}`} onClick={clickEvent => { clickEvent.stopPropagation(); if (event.academicEventId == null) setEventToDelete(event); else deleteEvent(event); }}>×</button>}
              </div>
            </article>)}
          </div>
        </aside>
      </div>}
      {modal && <EventModal key={`${editingEvent ? 'edit' : 'view'}-${modal === 'personal' ? 'new' : modal.id}`} event={modal} editing={editingEvent !== null} selectedDate={selectedDate} close={closeModal} save={async data => { try { if (editingEvent) { await updateAgendaEvent(editingEvent.id, data); showMessage('Evento personal actualizado.'); } else { await addAgendaEvent(data); showMessage('Evento personal guardado.'); } closeModal(); await load(); } catch (error) { showMessage(error instanceof Error ? error.message : 'No se pudo guardar el evento.', true); } }} />}
      {eventToDelete && <div className="agenda-modal-backdrop" role="presentation" onMouseDown={() => setEventToDelete(null)}><div className="agenda-confirmation" role="alertdialog" aria-modal="true" aria-labelledby="delete-event-title" onMouseDown={event => event.stopPropagation()}>
        <h2 id="delete-event-title">¿Eliminar evento?</h2>
        <p><strong>{eventToDelete.title}</strong> es un evento personal, ¿querés eliminarlo?</p>
        <div className="agenda-confirmation__actions"><button type="button" className="agenda-confirmation__cancel" onClick={() => setEventToDelete(null)}>Cancelar</button><button type="button" className="btn btn--primary" onClick={() => { deleteEvent(eventToDelete); setEventToDelete(null); }}>Eliminar</button></div>
      </div></div>}
    </div>
  );
}

function EventModal({ event, editing = false, selectedDate, close, save }: { event: AgendaEvent | 'personal'; editing?: boolean; selectedDate: string | null; close: () => void; save: (data: Partial<AgendaEvent>) => Promise<void> }) {
  const personal = event === 'personal';
  const form = personal || editing;
  const [title, setTitle] = useState(form ? (personal ? '' : event.title) : '');
  const [description, setDescription] = useState(form ? (personal ? '' : event.description) : '');
  const [startDate, setStartDate] = useState(form ? (personal ? selectedDate ?? '' : event.startDate) : '');
  const [endDate, setEndDate] = useState(form ? (personal ? selectedDate ?? '' : event.endDate) : '');
  const [startTime, setStartTime] = useState(form && !personal ? event.startTime?.slice(0, 5) ?? '' : '');
  const [endTime, setEndTime] = useState(form && !personal ? event.endTime?.slice(0, 5) ?? '' : '');
  const [allDay, setAllDay] = useState(!startTime);
  const [category, setCategory] = useState(personal ? categories[0] : event.category === 'PARCIAL' ? 'EXAMEN' : event.category);
  const [color, setColor] = useState(form ? (personal ? '#000000' : event.color) : '#000000');
  const [dateError, setDateError] = useState('');
  const originalDescription = editing && event !== 'personal' ? event.description : '';
  const descriptionTooLong = description.length > 300 && description !== originalDescription;
  const submit = (formEvent: FormEvent) => {
    formEvent.preventDefault();
    if (descriptionTooLong) return;
    const effectiveEndDate = endDate || startDate;
    if (form && (!startDate || startDate > effectiveEndDate)) {
      setDateError('La fecha desde no puede ser posterior a la fecha hasta.');
      return;
    }
    if (form && !allDay && (!startTime || !endTime)) {
      setDateError('Indicá la hora de inicio y la de fin.');
      return;
    }
    if (form && !allDay && startDate === effectiveEndDate && startTime >= endTime) {
      setDateError('La hora de fin tiene que ser posterior a la de inicio.');
      return;
    }
    setDateError('');
    if (form) void save({ academicEventId: null, title, description, startDate, endDate: effectiveEndDate, startTime: allDay ? null : startTime, endTime: allDay ? null : endTime, category, color });
  };
  return <div className="agenda-modal-backdrop" role="presentation" onMouseDown={close}><div className="agenda-modal" role="dialog" aria-modal="true" aria-labelledby="agenda-modal-title" onMouseDown={event => event.stopPropagation()}>
    <header><h2 id="agenda-modal-title">{personal ? 'Nuevo evento personal' : editing ? 'Editar evento personal' : event.title}</h2><button type="button" onClick={close} aria-label="Cerrar">×</button></header>
    {form ? <form onSubmit={submit}><label><span className="field-label">Título {!title.trim() && <span className="required-tag">Obligatorio</span>}</span><input required value={title} onChange={event => setTitle(event.target.value)} /></label><label><span className="field-label">Descripción {!description.trim() && <span className="opcional-tag">Opcional</span>}</span><textarea maxLength={300} value={description} onChange={event => setDescription(event.target.value)} /><small>{description.length}/300 caracteres<strong role="status">{description.length === 300 ? ' · Llegaste al límite.' : ''}</strong></small>{descriptionTooLong && <span className="agenda-form-error" role="alert">La descripción no puede superar los 300 caracteres.</span>}</label><div className="agenda-form-row"><label><span className="field-label">Desde {!startDate && <span className="required-tag">Obligatorio</span>}</span><input required type="date" max={endDate || undefined} value={startDate} onChange={event => { setStartDate(event.target.value); setDateError(''); }} /></label><label><span className="field-label">Hasta {!endDate && <span className="opcional-tag">Opcional</span>}</span><input type="date" min={startDate || undefined} value={endDate} onChange={event => { setEndDate(event.target.value); setDateError(''); }} /></label></div><label className="agenda-checkbox"><input type="checkbox" checked={allDay} onChange={event => { setAllDay(event.target.checked); setDateError(''); }} />Todo el día</label>{!allDay && <div className="agenda-form-row"><label><span className="field-label">Hora de inicio {!startTime && <span className="required-tag">Obligatorio</span>}</span><input required type="time" value={startTime} onChange={event => { setStartTime(event.target.value); setDateError(''); }} /></label><label><span className="field-label">Hora de fin {!endTime && <span className="required-tag">Obligatorio</span>}</span><input required type="time" value={endTime} onChange={event => { setEndTime(event.target.value); setDateError(''); }} /></label></div>}{dateError && <p className="agenda-form-error" role="alert">{dateError}</p>}<div className="agenda-form-row"><label><span className="field-label">Tipo {!category && <span className="required-tag">Obligatorio</span>}</span><select required value={category} onChange={event => setCategory(event.target.value)}>{categories.map(value => <option key={value}>{value}</option>)}</select></label><label className="agenda-color-field">Color<input className="agenda-color-input" aria-label="Color del evento" type="color" value={color} onChange={event => setColor(event.target.value)} /></label></div><button className="btn btn--primary" type="submit">{editing ? 'Guardar cambios' : 'Guardar evento'}</button></form> : <div className="agenda-modal__detail"><p><strong>Tipo:</strong> {event.category === 'PARCIAL' ? 'EXAMEN' : event.category}</p><p>{event.description || 'Sin descripción.'}</p><p><strong>Desde:</strong> {dateFormatter.format(dateOnly(event.startDate))}</p><p><strong>Hasta:</strong> {dateFormatter.format(dateOnly(event.endDate))}</p><p><strong>Horario:</strong> {timeLabel(event)}</p>{event.location && <p><strong>Lugar:</strong> {event.location}</p>}</div>}
  </div></div>;
}
