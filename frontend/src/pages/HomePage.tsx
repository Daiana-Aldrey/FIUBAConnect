import PageHeading from '../components/PageHeading';
import { useEffect, useMemo, useState } from 'react';
import { HomeIcon, type HomeIconName } from '../components/Icons';
import { Link } from 'react-router-dom';
import { fetchAgenda, type AgendaEvent } from '../api/agenda';
import { fetchAcademicStatus, type AcademicStatus } from '../api/academic';
import ActivityItem from '../components/activity/ActivityItem';
import ForumFeed from '../components/forum/ForumFeed';
import { http } from '../api/http';
import { KIND_LABELS, listLibraryItems, type LibraryItem } from '../api/library';
import LibraryKindIcon from '../components/library/LibraryKindIcon';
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
  const [libraryItems, setLibraryItems] = useState<LibraryItem[] | null>(null);
  const [libraryTotal, setLibraryTotal] = useState(0);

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
        const data = await http.get<{ items?: ActivityItemDto[] }>('/api/activity?page=0&size=3');
        setActivityItems(data.items || []);
      } catch {
        setActivityItems([]);
      } finally {
        setActivityLoading(false);
      }
    }

    void loadActivity();

    listLibraryItems({ sort: 'recent', page: 0 }, 4)
      .then(page => {
        setLibraryItems(page.items);
        setLibraryTotal(page.total_elements);
      })
      .catch(() => setLibraryItems([]));
  }, []);

  const percentage = academicStatus?.creditProgress?.percentage ?? 0;
  const countedCredits = academicStatus?.creditProgress?.countedCredits ?? academicStatus?.approvedCredits ?? 0;
  const requiredCredits = academicStatus?.creditProgress?.requiredCredits ?? 0;

  return (
    <div className="home-page">
      <header className="home-heading">
        <PageHeading eyebrow="Mi espacio" title="Hola, qué bueno verte." description="Todo lo que necesitás para organizar tu semana en un solo lugar." />
      </header>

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
          <section className="home-panel home-feed" aria-labelledby="feed-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Para vos</p><h2 id="feed-title">Recomendado en los foros</h2></div>
              <Link className="home-text-button" to="/foros">Ir a Foros <HomeIcon name="arrow" size={16} /></Link>
            </header>
            <ForumFeed pageSize={5} compact />
          </section>
        </div>

        <div className="home-dashboard__secondary">
          <section className="home-panel home-agenda" aria-labelledby="agenda-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Hoy · {dayLabel}</p><h2 id="agenda-title">Tu agenda</h2></div>
              <Link className="home-text-button" to="/agenda">Ver <HomeIcon name="arrow" size={16} /></Link>
            </header>
            {agendaError ? (
              <div className="home-empty home-empty--compact">
                <h3>No se pudo cargar tu agenda</h3>
                <p>Intentá nuevamente más tarde.</p>
              </div>
            ) : upcomingEvents.length === 0 ? (
              <Link className="home-empty home-empty--compact home-empty--link" to="/agenda">
                <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="calendar" size={22} /></span>
                <h3>Semana libre</h3>
                <p>No tenés eventos en los próximos 7 días.</p>
              </Link>
            ) : (
              <div className="home-agenda__events">
                {upcomingEvents.slice(0, 5).map(event => (
                  <Link className="home-agenda__event" to="/agenda" key={event.id} style={{ borderLeftColor: event.color }}>
                    <span>
                      <strong>{event.title}</strong>
                      <small>{event.startDate === event.endDate ? event.startDate : `${event.startDate} — ${event.endDate}`}</small>
                    </span>
                    <HomeIcon name="chevron" size={14} />
                  </Link>
                ))}
                {upcomingEvents.length > 5 && (
                  <Link className="home-text-button" to="/agenda">+{upcomingEvents.length - 5} eventos más</Link>
                )}
              </div>
            )}
          </section>

          <section className="home-panel home-library" aria-labelledby="library-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Guardados</p><h2 id="library-title">Mi biblioteca</h2></div>
              <Link className="home-text-button" to="/biblioteca">
                {libraryTotal > 0 ? `Ver ${libraryTotal}` : 'Abrir'} <HomeIcon name="arrow" size={16} />
              </Link>
            </header>
            {libraryItems === null ? (
              <p className="home-muted">Cargando tu biblioteca…</p>
            ) : libraryItems.length === 0 ? (
              <Link className="home-empty home-empty--compact home-empty--link" to="/biblioteca">
                <span className="home-icon-tile home-icon-tile--warm"><HomeIcon name="bookmark" size={22} /></span>
                <h3>Lo importante, a mano</h3>
                <p>Guardá publicaciones del foro o subí tus apuntes, notas y enlaces.</p>
              </Link>
            ) : (
              <ul className="home-library__list">
                {libraryItems.map(item => (
                  <li key={item.id}>
                    <Link
                      to={item.source_post ? `/foros/p/${item.source_post.id}` : `/biblioteca?item=${item.id}`}
                      className="home-library__item"
                    >
                      <span className="home-library__icon"><LibraryKindIcon kind={item.kind} size={18} /></span>
                      <span className="home-library__text">
                        <strong>{item.title}</strong>
                        <small>
                          {item.origin === 'COMMUNITY' ? 'Del foro' : KIND_LABELS[item.kind]}
                          {item.subject ? ` · ${item.subject.name}` : ''}
                        </small>
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </section>

          <section className="home-panel home-activity" aria-labelledby="activity-title">
            <header className="home-panel__header">
              <div><p className="home-eyebrow">Lo último</p><h2 id="activity-title">Mi actividad</h2></div>
              <Link className="home-text-button" to="/actividad">Ver toda <HomeIcon name="arrow" size={16} /></Link>
            </header>
            {activityLoading ? (
              <p className="home-muted">Cargando actividad…</p>
            ) : activityItems.length === 0 ? (
              <div className="home-empty home-empty--compact">
                <h3>Todavía no hay actividad</h3>
                <p>Tus publicaciones, comentarios y conexiones aparecerán acá.</p>
              </div>
            ) : (
              <div className="foros-list" style={{ gap: 4 }}>
                {activityItems.map(item => <ActivityItem key={item.id} item={item} compact />)}
              </div>
            )}
          </section>
        </div>
      </div>
    </div>
  );
}