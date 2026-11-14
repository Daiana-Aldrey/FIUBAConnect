import { useEffect, useMemo, useState } from 'react';
import HomeIcon, { type HomeIconName } from '../components/HomeIcon';
import { Link } from 'react-router-dom';
import { fetchAgenda, type AgendaEvent } from '../api/agenda';
import { fetchAcademicStatus, type AcademicStatus } from '../api/academic';
import ActivityItem from '../components/activity/ActivityItem';
import '../styles/home.css';

interface ActivityItemDto {
  id: number;
  actionType: string;
  targetType: string;
  targetId: number;
  subjectCode: string | null;
  metadata: Record<string, any>;
  createdAt: string;
}

const academicActions: { title: string; description: string; icon: HomeIconName; tone: string }[] = [
  { title: 'Situación académica', description: 'Consultá tus materias, cursadas, notas y correlatividades.', icon: 'grid', tone: 'purple' },
  { title: 'Agendar evento', description: 'Sumá un parcial, entrega o evento personal.', icon: 'plus', tone: 'blue' },
];

function localDate(value: Date) {
  return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`;
}

// Componente para la circunferencia interactiva de porcentaje
function ProgressRing({ percentage }: { percentage: number }) {
  const radius = 22;
  const stroke = 3.5;
  const normalizedRadius = radius - stroke / 2;
  const circumference = normalizedRadius * 2 * Math.PI;
  const strokeDashoffset = circumference - (Math.min(100, Math.max(0, percentage)) / 100) * circumference;

  return (
    <div className="home-progress__ring-container">
      <svg height={radius * 2} width={radius * 2} className="home-progress__svg">
        {/* Anillo de fondo */}
        <circle
          stroke="var(--app-border)"
          fill="transparent"
          strokeWidth={stroke}
          r={normalizedRadius}
          cx={radius}
          cy={radius}
        />
        {/* Anillo verde de progreso */}
        <circle
          stroke="var(--color-accent)"
          fill="transparent"
          strokeWidth={stroke}
          strokeDasharray={`${circumference} ${circumference}`}
          style={{ strokeDashoffset, transition: 'stroke-dashoffset 0.6s ease-in-out' }}
          strokeLinecap="round"
          r={normalizedRadius}
          cx={radius}
          cy={radius}
          transform={`rotate(-90 ${radius} ${radius})`}
        />
      </svg>
      <span className="home-progress__ring-text">
        {percentage > 0 ? `${Math.round(percentage)}%` : '—'}
      </span>
    </div>
  );
}

export default function HomePage() {
  const today = new Date();
  const dayLabel = new Intl.DateTimeFormat('es-AR', { weekday: 'long', day: 'numeric', month: 'long' }).format(today);

  const [agenda, setAgenda] = useState<AgendaEvent[]>([]);
  const [agendaError, setAgendaError] = useState(false);
  const [academicStatus, setAcademicStatus] = useState<AcademicStatus | null>(null);
  const [activityItems, setActivityItems] = useState<ActivityItemDto[]>([]);
  const [activityLoading, setActivityLoading] = useState(true);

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

    void fetchAcademicStatus()
      .then(setAcademicStatus)
      .catch(() => setAcademicStatus(null));

    async function loadActivity() {
      setActivityLoading(true);
      try {
        const res = await fetch(`/api/activity?page=0&size=10`, {
          credentials: 'include',
          headers: { Accept: 'application/json' }
        });
        if (!res.ok) throw new Error('No se pudo cargar la actividad');
        const data = await res.json();
        setActivityItems(data.items || []);
      } catch (e) {
        console.error('Error cargando actividad en home:', e);
        setActivityItems([]);
      } finally {
        setActivityLoading(false);
      }
    }

    void loadActivity();
  }, []);

  const percentage = academicStatus?.creditProgress?.percentage ?? 0;
  const countedCredits = academicStatus?.creditProgress?.countedCredits ?? academicStatus?.approvedCredits ?? 0;
  const requiredCredits = academicStatus?.creditProgress?.requiredCredits ?? 0;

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
          {academicActions.map(action => (
            <Link
              className="home-academic-card"
              to={action.title === 'Agendar evento' ? '/agenda' : '/situacion-academica'}
              key={action.title}
            >
              <span className={`home-icon-tile home-icon-tile--${action.tone}`}>
                <HomeIcon name={action.icon} />
              </span>

              <span className="home-academic-card__text">
                <strong>{action.title}</strong>
                <span>{action.description}</span>
              </span>

              <HomeIcon name="chevron" size={14} />
            </Link>
          ))}

          <div className="home-academic-card home-academic-card--static">
            <ProgressRing percentage={percentage} />

            <span className="home-academic-card__text">
              <span className="home-eyebrow home-eyebrow--compact">PROGRESO DE CARRERA</span>
              <strong>
                {percentage > 0 ? `${percentage.toLocaleString('es-AR')}% completado` : 'Tu progreso, en un solo lugar'}
              </strong>
              <span>
                {requiredCredits > 0
                  ? `${countedCredits} de ${requiredCredits} créditos aprobados`
                  : 'Agregá tus materias para conocer tu avance.'}
              </span>
            </span>
          </div>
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
            {activityLoading ? (
              <div className="home-empty" style={{ textAlign: 'center', padding: 12 }}>
                <p style={{ fontSize: '0.8rem', color: 'var(--color-muted)' }}>Cargando actividad…</p>
              </div>
            ) : activityItems.length === 0 ? (
              <div className="home-empty">
                <span className="home-icon-tile home-icon-tile--green"><HomeIcon name="message" size={24} /></span>
                <h3>Todavía no hay actividad</h3>
                <p>Tus publicaciones, comentarios, solicitudes de conexión y más aparecerán aquí.</p>
              </div>
            ) : (
              <div className="foros-list" style={{ gap: 4 }}>
                {activityItems.map((item) => (
                  <ActivityItem key={item.id} item={item} />
                ))}
              </div>
            )}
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
        </div>
      </div>
    </div>
  );
}