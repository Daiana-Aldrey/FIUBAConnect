import { FormEvent, useEffect, useMemo, useState } from 'react';
import { addAgendaEvent, deleteAgendaEvent, fetchAcademicEvents, fetchAgenda, updateAgendaEvent, type AgendaEvent } from '../api/agenda';
import HomeIcon from '../components/HomeIcon';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import '../styles/agenda.css';

type View = 'year' | 'month' | 'mine';
const monthFormatter = new Intl.DateTimeFormat('es-AR', { month: 'long', year: 'numeric' });
const dateFormatter = new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short', year: 'numeric' });
const categories = ['RECORDATORIO', 'PARCIAL', 'ENTREGA', 'DEFENSA'];

function dateOnly(value: string) { return new Date(`${value}T00:00:00`); }
function isoDate(value: Date) { return value.toISOString().slice(0, 10); }
function overlaps(event: AgendaEvent, date: string) { return event.startDate <= date && event.endDate >= date; }

export default function AgendaPage() {
  const today = new Date();
  const [active, setActive] = useState(new Date(today.getFullYear(), today.getMonth(), 1));
  const [academic, setAcademic] = useState<AgendaEvent[]>([]);
  const [mine, setMine] = useState<AgendaEvent[]>([]);
  const [view, setView] = useState<View>('mine');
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
    } else {
      setMessage({ text: 'No se pudo cargar tu agenda personal.', error: true });
    }
    setLoading(false);
  };
  useEffect(() => { void load(); }, [active.getFullYear()]);

  const displayed = view === 'mine'
    ? mine
    : view === 'month'
      ? [...academic, ...mine.filter(event => event.academicEventId === null)]
      : academic;
  const calendarEvents = view === 'mine'
    ? mine
    : [...academic, ...mine.filter(event => event.academicEventId === null)];
  const filtered = useMemo(() => {
    const events = view === 'month'
      ? displayed.filter(event => event.startDate.slice(0, 7) <= isoDate(active).slice(0, 7) && event.endDate.slice(0, 7) >= isoDate(active).slice(0, 7))
      : displayed;
    return selectedDate ? events.filter(event => overlaps(event, selectedDate)) : events;
  }, [active, displayed, selectedDate, view]);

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
  const deleteEvent = (event: AgendaEvent) => {
    void deleteAgendaEvent(event.id).then(() => { showMessage('Evento eliminado.'); return load(); }).catch(error => showMessage(error.message, true));
  };

  return (
    <div className="agenda-page">
      {message && <div className={`toast-notification toast-notification--${message.error ? 'error' : 'success'}`} role={message.error ? 'alert' : 'status'}>{message.text}</div>}
      <header className="agenda-heading">
        <div><p className="home-eyebrow">Organizá tu cursada</p><h1>Agenda</h1><p>Consultá las fechas académicas y sumá tus propios recordatorios.</p></div>
        <button className="btn btn--primary" type="button" onClick={() => setModal('personal')}><HomeIcon name="plus" size={16} /> Evento personal</button>
      </header>
      <div className="agenda-layout">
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
                <div>{dayEvents.slice(0, 3).map(event => <i key={`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`} style={{ backgroundColor: event.color }} title={event.title} />)}</div>
              </button>;
            })}
          </div>
          {loading && <p className="agenda-status">Cargando eventos…</p>}
        </section>
        <aside className="agenda-sidebar panel">
          <div className="agenda-sidebar__header"><div><p className="home-eyebrow">Eventos</p><h2>Tu calendario</h2></div><select value={view} onChange={event => { setView(event.target.value as View); setSelectedDate(null); }} aria-label="Vista de eventos"><option value="year">Eventos del año</option><option value="month">Eventos del mes</option><option value="mine">Mis eventos</option></select></div>
          <div className="agenda-events">
            {filtered.length === 0 && !loading ? <p className="agenda-empty">No hay eventos para esta vista.</p> : filtered.map(event => <article className="agenda-event-card" key={`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`} style={{ borderLeftColor: event.color }}>
              <button type="button" className="agenda-event-card__body" onClick={() => goToEvent(event)}><strong>{event.title}</strong><span>{dateFormatter.format(dateOnly(event.startDate))} — {dateFormatter.format(dateOnly(event.endDate))}</span></button>
              <div className="agenda-event-card__actions">
                {view !== 'mine' && <button type="button" className="agenda-event-action" aria-label={academicAgendaIds.has(event.id) ? `Quitar ${event.title} de mi agenda` : `Agregar ${event.title}`} onClick={() => {
                  if (academicAgendaIds.has(event.id)) {
                    const saved = mine.find(item => item.academicEventId === event.id);
                    if (saved) void deleteAgendaEvent(saved.id).then(() => { showMessage('Evento quitado de tu agenda.'); return load(); }).catch(error => showMessage(error.message, true));
                  } else {
                    void addAgendaEvent({ academicEventId: event.id }).then(() => { showMessage('Evento agregado a tu agenda.'); return load(); }).catch(error => showMessage(error.message, true));
                  }
                }}>{academicAgendaIds.has(event.id) ? '−' : <HomeIcon name="plus" size={15} />}</button>}
                <button type="button" className="agenda-event-action" aria-pressed={hidden.has(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`)} aria-label={`${hidden.has(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`) ? 'Mostrar' : 'Ocultar'} ${event.title}`} onClick={() => toggleHidden(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`)}><HomeIcon name={hidden.has(`${event.academicEventId === null ? 'personal' : 'academic'}-${event.id}`) ? 'eye-off' : 'eye'} size={15} /></button>
                {view === 'mine' && event.academicEventId == null && <button type="button" className="agenda-event-action" aria-label={`Editar ${event.title}`} onClick={clickEvent => { clickEvent.stopPropagation(); setEditingEvent(event); setModal(event); }}><HomeIcon name="edit" size={15} /></button>}
                {view === 'mine' && <button type="button" aria-label={`Eliminar ${event.title}`} onClick={clickEvent => { clickEvent.stopPropagation(); if (event.academicEventId == null) setEventToDelete(event); else deleteEvent(event); }}>×</button>}
              </div>
            </article>)}
          </div>
        </aside>
      </div>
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
  const [category, setCategory] = useState(form ? (personal ? categories[0] : event.category) : categories[0]);
  const [color, setColor] = useState(form ? (personal ? '#000000' : event.color) : '#000000');
  const [dateError, setDateError] = useState('');
  const submit = (formEvent: FormEvent) => {
    formEvent.preventDefault();
    const effectiveEndDate = endDate || startDate;
    if (form && (!startDate || startDate > effectiveEndDate)) {
      setDateError('La fecha desde no puede ser posterior a la fecha hasta.');
      return;
    }
    setDateError('');
    if (form) void save({ academicEventId: null, title, description, startDate, endDate: effectiveEndDate, category, color });
  };
  return <div className="agenda-modal-backdrop" role="presentation" onMouseDown={close}><div className="agenda-modal" role="dialog" aria-modal="true" aria-labelledby="agenda-modal-title" onMouseDown={event => event.stopPropagation()}>
    <header><h2 id="agenda-modal-title">{personal ? 'Nuevo evento personal' : editing ? 'Editar evento personal' : event.title}</h2><button type="button" onClick={close} aria-label="Cerrar">×</button></header>
    {form ? <form onSubmit={submit}><label>Título<input required value={title} onChange={event => setTitle(event.target.value)} /></label><label>Descripción (opcional)<textarea value={description} onChange={event => setDescription(event.target.value)} /></label><div className="agenda-form-row"><label>Desde<input required type="date" max={endDate || undefined} value={startDate} onChange={event => { setStartDate(event.target.value); setDateError(''); }} /></label><label>Hasta<input type="date" min={startDate || undefined} value={endDate} onChange={event => { setEndDate(event.target.value); setDateError(''); }} /></label></div>{dateError && <p className="agenda-form-error" role="alert">{dateError}</p>}<div className="agenda-form-row"><label>Tipo<select required value={category} onChange={event => setCategory(event.target.value)}>{categories.map(value => <option key={value}>{value}</option>)}</select></label><label className="agenda-color-field">Color<input className="agenda-color-input" aria-label="Color del evento" type="color" value={color} onChange={event => setColor(event.target.value)} /></label></div><button className="btn btn--primary" type="submit">{editing ? 'Guardar cambios' : 'Guardar evento'}</button></form> : <div className="agenda-modal__detail"><p>{event.description || 'Sin descripción.'}</p><p><strong>Desde:</strong> {dateFormatter.format(dateOnly(event.startDate))}</p><p><strong>Hasta:</strong> {dateFormatter.format(dateOnly(event.endDate))}</p></div>}
  </div></div>;
}
