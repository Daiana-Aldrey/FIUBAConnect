import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import { fetchAgenda, type AgendaEvent } from '../api/agenda';
import { fetchAcademicProgress, fetchAcademicStatus, type AcademicStatus } from '../api/academic';
import { fetchCurrentUser, getCachedCurrentUser } from '../api/auth';
import { fetchPersonalProfile, getCachedPersonalProfile } from '../api/profile';
import ActivityItem from '../components/activity/ActivityItem';
import ForumFeed from '../components/forum/ForumFeed';
import { http } from '../api/http';
import { KIND_LABELS, listLibraryItems, type LibraryItem } from '../api/library';
import LibraryKindIcon from '../components/library/LibraryKindIcon';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import { useModalDialog } from '../hooks/useModalDialog';
import WelcomeTutorialModal, {
  clearWelcomeTutorialPending,
  isWelcomeTutorialPending,
} from '../components/WelcomeTutorialModal';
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

type WidgetKey = 'recorrido' | 'foros' | 'agenda' | 'biblioteca' | 'actividad';
type WidgetVisibility = Record<WidgetKey, boolean>;

const DEFAULT_WIDGETS: WidgetVisibility = {
  recorrido: true,
  foros: true,
  agenda: true,
  biblioteca: true,
  actividad: true,
};

const WIDGET_META: { key: WidgetKey; label: string; desc: string }[] = [
  { key: 'recorrido', label: 'Tu recorrido académico', desc: 'Accesos rápidos y gráfico de progreso de carrera' },
  { key: 'foros', label: 'Recomendado en los foros', desc: 'Aportes destacados y apuntes de tus materias en curso' },
  { key: 'agenda', label: 'Tu agenda', desc: 'Próximos parciales, entregas y recordatorios semanales' },
  { key: 'biblioteca', label: 'Mi biblioteca', desc: 'Acceso rápido a tus apuntes e hilos guardados' },
  { key: 'actividad', label: 'Mi actividad', desc: 'Historial agrupado de tus últimas acciones en FIUBA Connect' },
];

function storageKeyFor(userKey: string) {
  return `fiuba_home_widgets:${userKey}`;
}

function readWidgets(userKey: string): WidgetVisibility {
  try {
    const raw = localStorage.getItem(storageKeyFor(userKey));
    if (!raw) return DEFAULT_WIDGETS;
    const parsed = JSON.parse(raw) as Partial<WidgetVisibility>;
    return {
      recorrido: parsed.recorrido ?? true,
      foros: parsed.foros ?? true,
      agenda: parsed.agenda ?? true,
      biblioteca: parsed.biblioteca ?? true,
      actividad: parsed.actividad ?? true,
    };
  } catch {
    return DEFAULT_WIDGETS;
  }
}

function localDate(value: Date) {
  return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`;
}

function formatShortAgendaDate(isoDate: string) {
  const parts = isoDate.split('-');
  if (parts.length !== 3) return isoDate;
  const date = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
  return new Intl.DateTimeFormat('es-AR', { day: 'numeric', month: 'short' }).format(date);
}

function formatActivityTime(isoDate: string) {
  return new Date(isoDate).toLocaleDateString('es-AR', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  });
}

type ActivityDisplayEntry =
  | { kind: 'single'; item: ActivityItemDto }
  | { kind: 'exchange_group'; id: string; subjectCode: string; items: ActivityItemDto[] };

function groupActivityEntries(items: ActivityItemDto[]): ActivityDisplayEntry[] {
  const postIdsWithCreation = new Set<number>();
  for (const item of items) {
    if (item.actionType === 'POST_CREATED') {
      const pid = Number(item.metadata?.post_id ?? item.targetId);
      if (Number.isFinite(pid)) postIdsWithCreation.add(pid);
    }
  }
  const deduplicated = items.filter(item => {
    if (item.actionType !== 'FILE_UPLOADED') return true;
    const pid = Number(item.metadata?.post_id ?? item.targetId);
    return !Number.isFinite(pid) || !postIdsWithCreation.has(pid);
  });

  const entries: ActivityDisplayEntry[] = [];
  let i = 0;
  while (i < deduplicated.length) {
    const current = deduplicated[i];
    if (current.actionType === 'EXCHANGE_REQUEST_SENT' && current.subjectCode) {
      const group: ActivityItemDto[] = [current];
      let j = i + 1;
      while (
        j < deduplicated.length
        && deduplicated[j].actionType === 'EXCHANGE_REQUEST_SENT'
        && deduplicated[j].subjectCode === current.subjectCode
      ) {
        group.push(deduplicated[j]);
        j += 1;
      }
      if (group.length >= 2) {
        entries.push({
          kind: 'exchange_group',
          id: `ex-group-${current.id}`,
          subjectCode: current.subjectCode,
          items: group,
        });
        i = j;
        continue;
      }
    }
    entries.push({ kind: 'single', item: current });
    i += 1;
  }
  return entries.slice(0, 4);
}

function ProgressRing({ percentage }: { percentage: number }) {
  const radius = 26;
  const stroke = 5;
  const normalizedRadius = radius - stroke / 2;
  const circumference = normalizedRadius * 2 * Math.PI;
  const clamped = Math.min(100, Math.max(0, percentage));
  const strokeDashoffset = circumference - (clamped / 100) * circumference;

  return (
    <div className="home-progress__ring-container" aria-hidden="true">
      <svg height={radius * 2} width={radius * 2} className="home-progress__svg">
        <circle
          stroke="#e2e8f0"
          fill="transparent"
          strokeWidth={stroke}
          r={normalizedRadius}
          cx={radius}
          cy={radius}
        />
        <circle
          stroke="var(--color-primary)"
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

interface CustomizeModalProps {
  initialVisibility: WidgetVisibility;
  onSave: (next: WidgetVisibility) => string | null;
  onClose: () => void;
}

function CustomizeHomeModal({ initialVisibility, onSave, onClose }: CustomizeModalProps) {
  const closeRef = useRef<HTMLButtonElement>(null);
  const dialogRef = useModalDialog(closeRef);
  const [draft, setDraft] = useState<WidgetVisibility>(initialVisibility);
  const [error, setError] = useState<string | null>(null);

  function handleToggle(key: WidgetKey, visible: boolean) {
    setError(null);
    setDraft(prev => ({ ...prev, [key]: visible }));
  }

  function handleRestoreDraft() {
    setError(null);
    setDraft(DEFAULT_WIDGETS);
  }

  function handleSubmit(event: React.FormEvent) {
    event.preventDefault();
    setError(null);
    const saveError = onSave(draft);
    if (saveError) {
      setError(saveError);
      return;
    }
    onClose();
  }

  return (
    <dialog
      ref={dialogRef}
      className="home-modal"
      aria-labelledby="customize-home-title"
      onCancel={event => {
        event.preventDefault();
        onClose();
      }}
      onClick={event => {
        if (event.target === dialogRef.current) onClose();
      }}
    >
      <div className="home-modal__header">
        <div>
          <span className="home-modal__eyebrow">Configuración de vista</span>
          <h3 id="customize-home-title">Personalizar inicio</h3>
        </div>
        <button
          ref={closeRef}
          type="button"
          className="home-modal__close"
          onClick={onClose}
          aria-label="Cerrar panel de personalización"
        >
          <HomeIcon name="close" size={18} />
        </button>
      </div>

      <form className="home-modal__form" onSubmit={handleSubmit}>
        <div className="home-modal__body">
          <p className="home-modal__intro">
            Elegí qué módulos querés ver en tu panel principal de FIUBA Connect.
          </p>

          <div className="home-toggles-list">
            {WIDGET_META.map(item => {
              const enabled = draft[item.key];
              return (
                <label key={item.key} className="home-toggle-row">
                  <div className="home-toggle-row__info">
                    <strong>{item.label}</strong>
                    <span>{item.desc}</span>
                  </div>
                  <span className="home-switch">
                    <input
                      type="checkbox"
                      checked={enabled}
                      onChange={event => handleToggle(item.key, event.target.checked)}
                    />
                    <span className="home-switch__track" aria-hidden="true" />
                  </span>
                </label>
              );
            })}
          </div>

          {error && (
            <div className="form-error-slot">
              <p className="inline-error-message" role="alert">
                {error}
              </p>
            </div>
          )}
        </div>

        <div className="home-modal__footer">
          <button type="button" className="home-modal__restore" onClick={handleRestoreDraft}>
            <HomeIcon name="rotate-ccw" size={14} />
            <span>Restaurar predeterminado</span>
          </button>
          <div className="home-modal__actions">
            <button type="button" className="home-modal__cancel" onClick={onClose}>
              Cancelar
            </button>
            <button type="submit" className="home-modal__done">
              Guardar cambios
            </button>
          </div>
        </div>
      </form>
    </dialog>
  );
}

export default function HomePage() {
  const today = new Date();
  const dayLabel = new Intl.DateTimeFormat('es-AR', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
  }).format(today);

  const cachedProfile = getCachedPersonalProfile();
  const cachedAuth = getCachedCurrentUser();
  const initialFirstName = cachedProfile?.firstName?.trim() || cachedAuth?.givenName?.trim() || '';
  const initialUserKey = cachedProfile?.institutionalEmail || cachedAuth?.email || 'default';

  const location = useLocation();
  const navigate = useNavigate();
  const locationState = location.state as { showWelcomeTutorial?: boolean } | null;

  const [firstName, setFirstName] = useState(initialFirstName);
  const [userKey, setUserKey] = useState(initialUserKey);
  const [widgets, setWidgets] = useState<WidgetVisibility>(() => readWidgets(initialUserKey));
  const [customizeOpen, setCustomizeOpen] = useState(false);
  const [tutorialOpen, setTutorialOpen] = useState(
    () => Boolean(locationState?.showWelcomeTutorial) || isWelcomeTutorialPending(initialUserKey),
  );
  const [toastMessage, setToastMessage] = useAutoDismiss<string | null>(null, 3500);

  const [agenda, setAgenda] = useState<AgendaEvent[]>([]);
  const [agendaError, setAgendaError] = useState(false);
  const [academicStatus, setAcademicStatus] = useState<AcademicStatus | null>(null);
  const [inProgressCount, setInProgressCount] = useState(0);
  const [activityItems, setActivityItems] = useState<ActivityItemDto[]>([]);
  const [activityLoading, setActivityLoading] = useState(true);
  const [expandedGroups, setExpandedGroups] = useState<Record<string, boolean>>({});
  const [libraryItems, setLibraryItems] = useState<LibraryItem[] | null>(null);
  const [libraryTotal, setLibraryTotal] = useState(0);

  const upcomingEvents = useMemo(() => {
    const todayValue = localDate(today);
    const limitValue = localDate(new Date(today.getFullYear(), today.getMonth(), today.getDate() + 7));
    return agenda
      .filter(event => event.endDate >= todayValue && event.startDate <= limitValue)
      .sort((first, second) => first.startDate.localeCompare(second.startDate));
  }, [agenda]);

  const activityEntries = useMemo(() => groupActivityEntries(activityItems), [activityItems]);

  useEffect(() => {
    let active = true;

    fetchPersonalProfile()
      .then(profile => {
        if (!active) return;
        if (profile.firstName?.trim()) {
          setFirstName(profile.firstName.trim());
        }
        if (profile.institutionalEmail) {
          setUserKey(profile.institutionalEmail);
          setWidgets(readWidgets(profile.institutionalEmail));
          if (isWelcomeTutorialPending(profile.institutionalEmail)) {
            setTutorialOpen(true);
          }
        }
      })
      .catch(() => {
        fetchCurrentUser()
          .then(auth => {
            if (!active || !auth) return;
            if (auth.givenName?.trim()) setFirstName(auth.givenName.trim());
            if (auth.email) {
              setUserKey(auth.email);
              setWidgets(readWidgets(auth.email));
              if (isWelcomeTutorialPending(auth.email)) {
                setTutorialOpen(true);
              }
            }
          })
          .catch(() => undefined);
      });

    const handleProfileUpdate = () => {
      const updated = getCachedPersonalProfile();
      if (updated?.firstName?.trim()) setFirstName(updated.firstName.trim());
    };
    window.addEventListener('profileUpdated', handleProfileUpdate);

    void fetchAgenda()
      .then(setAgenda)
      .catch(() => setAgendaError(true));

    void fetchAcademicStatus()
      .then(setAcademicStatus)
      .catch(() => setAcademicStatus(null));

    void fetchAcademicProgress()
      .then(progress => {
        if (!active) return;
        setInProgressCount(progress.courses.filter(c => c.state === 'IN_PROGRESS').length);
      })
      .catch(() => undefined);

    async function loadActivity() {
      setActivityLoading(true);
      try {
        const data = await http.get<{ items?: ActivityItemDto[] }>('/api/activity?page=0&size=8');
        if (active) setActivityItems(data.items || []);
      } catch {
        if (active) setActivityItems([]);
      } finally {
        if (active) setActivityLoading(false);
      }
    }

    void loadActivity();

    listLibraryItems({ sort: 'recent', page: 0 }, 4)
      .then(page => {
        if (!active) return;
        setLibraryItems(page.items);
        setLibraryTotal(page.total_elements);
      })
      .catch(() => {
        if (active) setLibraryItems([]);
      });

    return () => {
      active = false;
      window.removeEventListener('profileUpdated', handleProfileUpdate);
    };
  }, []);

  function saveWidgets(next: WidgetVisibility): string | null {
    try {
      localStorage.setItem(storageKeyFor(userKey), JSON.stringify(next));
      setWidgets(next);
      setToastMessage('Preferencias del inicio guardadas.');
      return null;
    } catch {
      return 'No se pudieron guardar tus preferencias de inicio.';
    }
  }

  function restoreDefaultWidgets() {
    try {
      localStorage.setItem(storageKeyFor(userKey), JSON.stringify(DEFAULT_WIDGETS));
      setWidgets(DEFAULT_WIDGETS);
      setToastMessage('Vista predeterminada restaurada.');
    } catch {
      setToastMessage(null);
    }
  }

  function toggleActivityGroup(id: string) {
    setExpandedGroups(prev => ({ ...prev, [id]: !prev[id] }));
  }

  function handleCloseTutorial() {
    clearWelcomeTutorialPending(userKey);
    setTutorialOpen(false);
    if (locationState?.showWelcomeTutorial) {
      navigate(location.pathname, { replace: true, state: null });
    }
  }

  const percentage = academicStatus?.creditProgress?.percentage ?? 0;
  const countedCredits = academicStatus?.creditProgress?.countedCredits ?? academicStatus?.approvedCredits ?? 0;
  const requiredCredits = academicStatus?.creditProgress?.requiredCredits ?? 0;

  const anyRightVisible = widgets.agenda || widgets.biblioteca || widgets.actividad;
  const anyVisible = widgets.recorrido || widgets.foros || anyRightVisible;

  const dashboardClass = [
    'home-dashboard',
    !anyRightVisible ? 'home-dashboard--single' : '',
    !widgets.foros && anyRightVisible ? 'home-dashboard--widgets-only' : '',
  ]
    .filter(Boolean)
    .join(' ');

  return (
    <div className="home-page">
      {toastMessage && (
        <div className="toast-notification toast-notification--success" role="status">
          <span>{toastMessage}</span>
        </div>
      )}

      <header className="home-hero">
        <div className="home-hero__text">
          <p className="home-eyebrow">MI ESPACIO</p>
          <h1>{firstName ? `Hola, ${firstName}. Qué bueno verte.` : 'Hola, qué bueno verte.'}</h1>
          <p className="home-hero__desc">
            Todo lo que necesitás para organizar tu semana en un solo lugar.
          </p>
        </div>

        <button
          type="button"
          className="home-customize-btn"
          onClick={() => setCustomizeOpen(true)}
        >
          <HomeIcon name="sliders" size={16} />
          <span>Personalizar inicio</span>
        </button>
      </header>

      {!anyVisible && (
        <section className="home-all-hidden" aria-live="polite">
          <span className="home-icon-tile home-icon-tile--slate">
            <HomeIcon name="grid" size={22} />
          </span>
          <h2>Ocultaste todos los bloques del inicio</h2>
          <p>Podés volver a activar las secciones que necesites desde el panel de personalización.</p>
          <button type="button" className="home-restore-btn" onClick={restoreDefaultWidgets}>
            <HomeIcon name="rotate-ccw" size={15} />
            <span>Restaurar vista predeterminada</span>
          </button>
        </section>
      )}

      {widgets.recorrido && (
        <section className="home-academic" aria-labelledby="academic-title">
          <div className="home-section-heading">
            <h2 id="academic-title">Tu recorrido académico</h2>
            <p className="home-section-hint">Tu progreso, tus materias y tus próximos pasos.</p>
          </div>

          <div className="home-academic__actions">
            <Link className="home-academic-card" to="/situacion-academica">
              <span className="home-icon-tile home-icon-tile--indigo">
                <HomeIcon name="grid" size={20} />
              </span>
              <span className="home-academic-card__text">
                <strong>Situación académica</strong>
                <span>Consultá tus materias, cursadas, notas y correlatividades.</span>
              </span>
              <span className="home-academic-card__chevron">
                <HomeIcon name="chevron" size={16} />
              </span>
            </Link>

            <Link className="home-academic-card" to="/agenda">
              <span className="home-icon-tile home-icon-tile--emerald">
                <HomeIcon name="plus" size={20} />
              </span>
              <span className="home-academic-card__text">
                <strong>Agendar evento</strong>
                <span>Sumá un parcial, entrega o evento personal.</span>
              </span>
              <span className="home-academic-card__chevron">
                <HomeIcon name="chevron" size={16} />
              </span>
            </Link>

            <Link className="home-academic-card" to="/situacion-academica">
              <ProgressRing percentage={percentage} />
              <span className="home-academic-card__text">
                <span className="home-eyebrow home-eyebrow--compact">PROGRESO DE CARRERA</span>
                <strong>
                  {percentage > 0
                    ? `${percentage.toLocaleString('es-AR', { maximumFractionDigits: 1 })}% completado`
                    : 'Tu progreso, en un solo lugar'}
                </strong>
                <span>
                  {requiredCredits > 0
                    ? `${countedCredits} de ${requiredCredits} créditos aprobados${inProgressCount > 0 ? ` · ${inProgressCount} en curso` : ''}`
                    : 'Agregá tus materias para conocer tu avance.'}
                </span>
              </span>
            </Link>
          </div>
        </section>
      )}

      {(widgets.foros || anyRightVisible) && (
        <div className={dashboardClass}>
          {widgets.foros && (
            <section className="home-dashboard__primary home-feed" aria-labelledby="feed-title">
              <header className="home-feed__header">
                <div>
                  <p className="home-eyebrow">PARA VOS · FOROS</p>
                  <h2 id="feed-title">Recomendado en los foros</h2>
                </div>
                <Link className="home-text-button" to="/foros">
                  <span>Ir a Foros</span>
                  <HomeIcon name="arrow" size={16} />
                </Link>
              </header>
              <ForumFeed pageSize={6} compact showControls />
            </section>
          )}

          {anyRightVisible && (
            <aside className="home-dashboard__secondary" aria-label="Resumen lateral">
              {widgets.agenda && (
                <section className="home-panel home-agenda" aria-labelledby="agenda-title">
                  <header className="home-panel__header">
                    <div>
                      <p className="home-eyebrow">HOY · {dayLabel}</p>
                      <h3 id="agenda-title">Tu agenda</h3>
                    </div>
                    <Link className="home-text-button" to="/agenda">
                      <span>Ver</span>
                      <HomeIcon name="arrow" size={15} />
                    </Link>
                  </header>

                  {agendaError ? (
                    <div className="home-empty-compact-box">
                      <div className="home-empty-compact-box__info">
                        <strong>No se pudo cargar tu agenda</strong>
                        <span>Intentá nuevamente más tarde.</span>
                      </div>
                    </div>
                  ) : upcomingEvents.length === 0 ? (
                    <div className="home-empty-compact-box">
                      <span className="home-icon-tile home-icon-tile--indigo">
                        <HomeIcon name="calendar" size={20} />
                      </span>
                      <div className="home-empty-compact-box__info">
                        <strong>Semana libre</strong>
                        <span>No tenés eventos en los próximos 7 días.</span>
                      </div>
                      <Link className="home-inline-pill-btn" to="/agenda">
                        <HomeIcon name="plus" size={14} />
                        <span>Agendar</span>
                      </Link>
                    </div>
                  ) : (
                    <div className="home-agenda__events">
                      {upcomingEvents.slice(0, 5).map(event => (
                        <Link
                          className="home-agenda-card"
                          to="/agenda"
                          key={event.id}
                          style={{ ['--agenda-accent' as string]: event.color || 'var(--color-accent)' }}
                        >
                          <span className="home-agenda-card__bar" aria-hidden="true" />
                          <span className="home-agenda-card__body">
                            <small>
                              {formatShortAgendaDate(event.startDate)}
                              {event.startTime ? ` · ${event.startTime.slice(0, 5)}` : ''}
                              {event.endDate !== event.startDate ? ` — ${formatShortAgendaDate(event.endDate)}` : ''}
                            </small>
                            <strong>{event.title}</strong>
                            {event.location && <span className="home-agenda-card__loc">{event.location}</span>}
                          </span>
                          <span className="home-academic-card__chevron">
                            <HomeIcon name="chevron" size={14} />
                          </span>
                        </Link>
                      ))}

                      {upcomingEvents.length > 5 ? (
                        <Link className="home-agenda__more-btn" to="/agenda">
                          <span>+{upcomingEvents.length - 5} eventos más</span>
                        </Link>
                      ) : (
                        <Link className="home-agenda__more-btn" to="/agenda">
                          <HomeIcon name="plus" size={14} />
                          <span>Agendar otro evento</span>
                        </Link>
                      )}
                    </div>
                  )}
                </section>
              )}

              {widgets.biblioteca && (
                <section className="home-panel home-library" aria-labelledby="library-title">
                  <header className="home-panel__header">
                    <div>
                      <p className="home-eyebrow home-eyebrow--subtle">GUARDADOS</p>
                      <h3 id="library-title">Mi biblioteca</h3>
                    </div>
                    <Link className="home-text-button" to="/biblioteca">
                      <span>{libraryTotal > 0 ? `Ver ${libraryTotal}` : 'Abrir'}</span>
                      <HomeIcon name="arrow" size={15} />
                    </Link>
                  </header>

                  {libraryItems === null ? (
                    <p className="home-muted">Cargando tu biblioteca…</p>
                  ) : libraryItems.length === 0 ? (
                    <Link className="home-empty-compact-box home-empty-compact-box--link" to="/biblioteca">
                      <span className="home-icon-tile home-icon-tile--warm">
                        <HomeIcon name="bookmark" size={20} />
                      </span>
                      <div className="home-empty-compact-box__info">
                        <strong>Lo importante, a mano</strong>
                        <span>Guardá publicaciones del foro o subí tus apuntes, notas y enlaces.</span>
                      </div>
                    </Link>
                  ) : (
                    <ul className="home-library__list">
                      {libraryItems.map(item => (
                        <li key={item.id}>
                          <Link
                            to={item.source_post ? `/foros/p/${item.source_post.id}` : `/biblioteca?item=${item.id}`}
                            className="home-library__item"
                          >
                            <span className={`home-library__icon home-library__icon--${item.kind.toLowerCase()}`}>
                              <LibraryKindIcon kind={item.kind} size={17} />
                            </span>
                            <span className="home-library__text">
                              <strong>{item.title}</strong>
                              <small>
                                {item.origin === 'COMMUNITY' ? 'Del foro' : KIND_LABELS[item.kind]}
                                {item.subject ? ` · ${item.subject.name}` : ''}
                              </small>
                            </span>
                            <span className="home-academic-card__chevron">
                              <HomeIcon name="chevron" size={14} />
                            </span>
                          </Link>
                        </li>
                      ))}
                    </ul>
                  )}
                </section>
              )}

              {widgets.actividad && (
                <section className="home-panel home-activity" aria-labelledby="activity-title">
                  <header className="home-panel__header">
                    <div>
                      <p className="home-eyebrow home-eyebrow--subtle">LO ÚLTIMO</p>
                      <h3 id="activity-title">Mi actividad</h3>
                    </div>
                    <Link className="home-text-button" to="/actividad">
                      <span>Ver toda</span>
                      <HomeIcon name="arrow" size={15} />
                    </Link>
                  </header>

                  {activityLoading ? (
                    <p className="home-muted">Cargando actividad…</p>
                  ) : activityEntries.length === 0 ? (
                    <div className="home-empty home-empty--compact">
                      <h3>Todavía no hay actividad</h3>
                      <p>Tus publicaciones, comentarios y conexiones aparecerán acá.</p>
                    </div>
                  ) : (
                    <div className="home-activity__list">
                      {activityEntries.map(entry => {
                        if (entry.kind === 'single') {
                          return <ActivityItem key={entry.item.id} item={entry.item} compact />;
                        }

                        const expanded = Boolean(expandedGroups[entry.id]);
                        return (
                          <div key={entry.id} className="home-activity-group">
                            <div className="home-activity-group__top">
                              <span className="home-activity-group__icon" aria-hidden="true">
                                <HomeIcon name="swap" size={15} />
                              </span>
                              <div className="home-activity-group__body">
                                <p className="home-activity-group__title">
                                  Publicaste {entry.items.length} cambios de comisión en {entry.subjectCode}
                                </p>
                                <div className="home-activity-group__meta">
                                  <span>{formatActivityTime(entry.items[0].createdAt)}</span>
                                  <span>·</span>
                                  <button
                                    type="button"
                                    className="home-activity-group__toggle"
                                    onClick={() => toggleActivityGroup(entry.id)}
                                    aria-expanded={expanded}
                                  >
                                    <span>{expanded ? 'Ocultar detalle' : `Ver detalle (${entry.items.length})`}</span>
                                    <HomeIcon name={expanded ? 'chevron-up' : 'chevron-down'} size={13} />
                                  </button>
                                </div>
                              </div>
                            </div>

                            {expanded && (
                              <div className="home-activity-group__details">
                                {entry.items.map(sub => (
                                  <Link
                                    key={sub.id}
                                    to="/vida-universitaria/cambio-comision"
                                    className="home-activity-group__subrow"
                                  >
                                    <span>{sub.subjectCode} · Cambio de comisión</span>
                                    <time dateTime={sub.createdAt}>{formatActivityTime(sub.createdAt)}</time>
                                  </Link>
                                ))}
                              </div>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  )}
                </section>
              )}
            </aside>
          )}
        </div>
      )}

      {customizeOpen && (
        <CustomizeHomeModal
          initialVisibility={widgets}
          onSave={saveWidgets}
          onClose={() => setCustomizeOpen(false)}
        />
      )}

      {tutorialOpen && !customizeOpen && (
        <WelcomeTutorialModal
          firstName={firstName}
          onClose={handleCloseTutorial}
        />
      )}
    </div>
  );
}
