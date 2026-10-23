import { useEffect, useMemo, useState } from 'react';
import HomeIcon, { type HomeIconName } from '../components/HomeIcon';
import { Link } from 'react-router-dom';
import { fetchAgenda, type AgendaEvent } from '../api/agenda';
import '../styles/home.css';

const academicActions: { title: string; description: string; icon: HomeIconName; tone: string }[] = [
  { title: 'Actualizar progreso', description: 'Importá el SIU o cargá materias manualmente.', icon: 'download', tone: 'green' },
  { title: 'Plan y correlatividades', description: 'Revisá requisitos y materias de tu plan.', icon: 'grid', tone: 'purple' },
  { title: 'Agendar evento', description: 'Sumá un parcial, entrega o evento personal.', icon: 'plus', tone: 'blue' },
];

function localDate(value: Date) {
  return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`;
}

export default function HomePage() {
  const today = new Date();
  const dayLabel = new Intl.DateTimeFormat('es-AR', { weekday: 'long', day: 'numeric', month: 'long' }).format(today);
  const [agenda, setAgenda] = useState<AgendaEvent[]>([]);
  const [agendaError, setAgendaError] = useState(false);
  const upcomingEvents = useMemo(() => {
    const todayValue = localDate(today);
    const limitValue = localDate(new Date(today.getFullYear(), today.getMonth(), today.getDate() + 7));
    return agenda
      .filter(event => event.endDate >= todayValue && event.startDate <= limitValue)
      .sort((first, second) => first.startDate.localeCompare(second.startDate));
  }, [agenda]);

  useEffect(() => {
    void fetchAgenda()
      .then(setAgenda)
      .catch(() => setAgendaError(true));
  }, []);

  return (
    <div className="home-page">
      <header className="home-heading">
        <p className="home-eyebrow">Mi espacio</p>
        <h1>Hola, qué bueno verte.</h1>
        <p>Todo lo que necesitás para organizar tu semana en un solo lugar.</p>
      </header>

      <nav className="home-tabs" aria-label="Secciones del inicio">
        <a href="#app-content" aria-current="page">Mi perfil</a>
        <button type="button" disabled title="Próximamente" aria-label="Muro (próximamente)">Muro</button>
      </nav>

      <section className="home-academic" aria-labelledby="academic-title">
        <div className="home-section-heading">
          <div><p className="home-eyebrow">Personalizá tu espacio</p><h2 id="academic-title">Tu recorrido académico</h2></div>
          <p className="home-section-hint">Tu progreso, tus materias y tus próximos pasos.</p>
        </div>
        <div className="home-academic__actions">
          {academicActions.map(action => action.title === 'Agendar evento' ? <Link className="home-academic-card" to="/agenda" key={action.title}>
              <span className={`home-icon-tile home-icon-tile--${action.tone}`}><HomeIcon name={action.icon} /></span>
              <span className="home-academic-card__text"><strong>{action.title}</strong><span>{action.description}</span></span>
              <HomeIcon name="chevron" size={14} />
            </Link> : <button className="home-academic-card" type="button" disabled key={action.title}>
              <span className={`home-icon-tile home-icon-tile--${action.tone}`}><HomeIcon name={action.icon} /></span>
              <span className="home-academic-card__text"><strong>{action.title}</strong><span>{action.description}</span></span>
              <span className="home-soon">Próximamente</span>
              <HomeIcon name="chevron" size={14} />
            </button>)}
        </div>
      </section>

      <div className="home-dashboard">
        <div className="home-dashboard__primary">
          <section className="home-panel home-agenda" aria-labelledby="agenda-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Hoy · {dayLabel}</p><h2 id="agenda-title">Tu agenda</h2></div>
              <Link className="home-text-button" to="/agenda">Ver agenda <HomeIcon name="arrow" size={16} /></Link>
            </header>
            {agendaError ? <div className="home-empty"><span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="calendar" size={24} /></span><h3>No se pudo cargar tu agenda</h3><p>Intentá nuevamente más tarde.</p></div> : upcomingEvents.length === 0 ? <Link className="home-empty home-empty--link" to="/agenda">
              <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="calendar" size={24} /></span>
              <h3>Tu semana empieza acá</h3>
              <p>No tenés eventos agendados para los próximos 7 días.</p>
            </Link> : <div className="home-agenda__events">{upcomingEvents.map(event => <Link className="home-agenda__event" to="/agenda" key={event.id} style={{ borderLeftColor: event.color }}>
              <span><strong>{event.title}</strong><small>{event.startDate === event.endDate ? event.startDate : `${event.startDate} — ${event.endDate}`}</small></span>
              <HomeIcon name="chevron" size={14} />
            </Link>)}</div>}
            <footer className="home-agenda__footer"><HomeIcon name="calendar" size={16} /><span>{upcomingEvents.length ? `${upcomingEvents.length} evento${upcomingEvents.length === 1 ? '' : 's'} en los próximos 7 días` : 'Sin eventos próximos para mostrar'}</span></footer>
          </section>

          <section className="home-panel home-activity" aria-labelledby="activity-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Para vos</p><h2 id="activity-title">Actividad reciente</h2></div>
              <button className="home-icon-button" type="button" disabled aria-label="Filtrar actividad (próximamente)" title="Próximamente"><HomeIcon name="filter" size={18} /></button>
            </header>
            <div className="home-empty">
              <span className="home-icon-tile home-icon-tile--green"><HomeIcon name="message" size={24} /></span>
              <h3>Conectate con tu comunidad</h3>
              <p>Acá vas a encontrar las novedades de tus materias, los foros y tus conexiones.</p>
            </div>
          </section>
        </div>

        <div className="home-dashboard__secondary">
          <section className="home-panel home-library" aria-labelledby="library-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Mi biblioteca</p><h2 id="library-title">Guardados</h2></div>
              <button className="home-icon-button" type="button" disabled aria-label="Agregar a guardados (próximamente)" title="Próximamente"><HomeIcon name="plus" size={18} /></button>
            </header>
            <div className="home-empty home-empty--compact">
              <span className="home-icon-tile home-icon-tile--warm"><HomeIcon name="bookmark" size={22} /></span>
              <h3>Lo importante, a mano</h3>
              <p>Tus apuntes y publicaciones guardadas aparecerán acá.</p>
            </div>
            <footer className="home-library__footer"><button className="home-text-button" type="button" disabled title="Próximamente">Abrir Mi Biblioteca <HomeIcon name="arrow" size={16} /></button></footer>
          </section>

          <section className="home-progress" aria-labelledby="progress-title">
            <span className="home-progress__ring" aria-hidden="true">—</span>
            <div><h2 id="progress-title">Progreso de carrera</h2><strong>Tu progreso, en un solo lugar</strong><p>Agregá tus materias para conocer tu avance.</p></div>
          </section>
        </div>
      </div>
    </div>
  );
}
