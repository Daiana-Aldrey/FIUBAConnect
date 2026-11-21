import { useRef, useState, type ReactNode } from 'react';
import { CheckIcon, HomeIcon } from './Icons';
import { useModalDialog } from '../hooks/useModalDialog';
import '../styles/welcome-tutorial.css';

const TUTORIAL_PENDING_PREFIX = 'fiuba_welcome_tutorial_pending:';

function normalizeUserKey(userKey?: string | null): string {
  const trimmed = userKey?.trim();
  return trimmed ? trimmed : 'default';
}

/** Marca que una cuenta recién creada debe ver el tutorial al entrar al Inicio. */
export function markWelcomeTutorialPending(userKey?: string | null): void {
  try {
    localStorage.setItem(`${TUTORIAL_PENDING_PREFIX}${normalizeUserKey(userKey)}`, '1');
  } catch {
    // Ignorar errores si localStorage no está disponible
  }
}

/** Indica si el usuario todavía tiene pendiente ver el tutorial inicial. */
export function isWelcomeTutorialPending(userKey?: string | null): boolean {
  try {
    const key = normalizeUserKey(userKey);
    return (
      localStorage.getItem(`${TUTORIAL_PENDING_PREFIX}${key}`) === '1' ||
      localStorage.getItem(`${TUTORIAL_PENDING_PREFIX}default`) === '1'
    );
  } catch {
    return false;
  }
}

/** Limpia la marca pendiente una vez que el usuario finaliza u omite el tutorial. */
export function clearWelcomeTutorialPending(userKey?: string | null): void {
  try {
    localStorage.removeItem(`${TUTORIAL_PENDING_PREFIX}${normalizeUserKey(userKey)}`);
    localStorage.removeItem(`${TUTORIAL_PENDING_PREFIX}default`);
  } catch {
    // Ignorar errores si localStorage no está disponible
  }
}

interface TutorialStep {
  id: string;
  badge: string;
  title: string;
  description: string;
  highlights: string[];
  visual: ReactNode;
}

const TUTORIAL_STEPS: TutorialStep[] = [
  {
    id: 'inicio-academico',
    badge: 'Inicio · Situación académica',
    title: 'Tu progreso y tu inicio, a medida',
    description:
      'Seguí tus materias aprobadas, créditos y correlatividades desde Situación académica, y elegí qué módulos ver primero en tu panel de Inicio.',
    highlights: ['Avance de carrera y correlativas', 'Panel de inicio personalizable'],
    visual: (
      <div className="wt-preview-academic" aria-hidden="true">
        <div className="wt-card-mini">
          <div className="wt-progress-mock">
            <div className="wt-ring-mock">
              <svg width="56" height="56" viewBox="0 0 56 56">
                <circle cx="28" cy="28" r="23" stroke="#e2e8f0" strokeWidth="5" fill="none" />
                <circle
                  cx="28"
                  cy="28"
                  r="23"
                  stroke="#1f5a47"
                  strokeWidth="5"
                  fill="none"
                  strokeLinecap="round"
                  strokeDasharray="144.5"
                  strokeDashoffset="46"
                  transform="rotate(-90 28 28)"
                />
              </svg>
              <span>68%</span>
            </div>
            <div className="wt-progress-mock__info">
              <strong>Progreso de carrera</strong>
              <small>162 de 240 créditos aprobados</small>
            </div>
          </div>
          <div className="wt-mini-pills">
            <span className="wt-mini-pill wt-mini-pill--green">18 aprobadas</span>
            <span className="wt-mini-pill wt-mini-pill--indigo">3 en curso</span>
          </div>
        </div>

        <div className="wt-home-blocks">
          <div className="wt-home-block-row">
            <span className="wt-home-block-row__left">
              <HomeIcon name="calendar" size={14} />
              Tu agenda
            </span>
            <span className="wt-switch-mini" />
          </div>
          <div className="wt-home-block-row">
            <span className="wt-home-block-row__left">
              <HomeIcon name="book" size={14} />
              Foros recomendados
            </span>
            <span className="wt-switch-mini" />
          </div>
          <div className="wt-home-block-row">
            <span className="wt-home-block-row__left">
              <HomeIcon name="bookmark" size={14} />
              Mi biblioteca
            </span>
            <span className="wt-switch-mini" />
          </div>
        </div>
      </div>
    ),
  },
  {
    id: 'planificador-agenda',
    badge: 'Planificador · Agenda',
    title: 'Armá tu cursada sin choques',
    description:
      'El Planificador genera combinaciones de horarios según tus días libres y sede, y sincroniza tus materias elegidas directo con tu Agenda.',
    highlights: ['Combinaciones sin superposición', 'Calendario FIUBA y eventos propios'],
    visual: (
      <div className="wt-preview-planner" aria-hidden="true">
        <div className="wt-card-mini wt-week-grid">
          <div className="wt-week-col">
            <span className="wt-week-col__head">Lun</span>
            <div className="wt-class-block wt-class-block--emerald">
              Análisis II
              <small>09:00 – 13:00</small>
            </div>
          </div>
          <div className="wt-week-col">
            <span className="wt-week-col__head">Mié</span>
            <div className="wt-class-block wt-class-block--indigo">
              Física I
              <small>14:00 – 18:00</small>
            </div>
          </div>
          <div className="wt-week-col">
            <span className="wt-week-col__head">Vie</span>
            <div className="wt-class-block wt-class-block--warm">
              Algoritmos
              <small>18:30 – 21:30</small>
            </div>
          </div>
        </div>

        <div className="wt-agenda-stack">
          <div className="wt-agenda-pill">
            <HomeIcon name="calendar" size={16} />
            <div>
              <strong>1er Parcial Análisis II</strong>
              <small>Jue 15 May · 14:00 hs</small>
            </div>
          </div>
          <div className="wt-agenda-pill wt-agenda-pill--blue">
            <HomeIcon name="clock" size={16} />
            <div>
              <strong>Entrega TP Grupal</strong>
              <small>Dom 18 May · Recordatorio</small>
            </div>
          </div>
        </div>
      </div>
    ),
  },
  {
    id: 'foros-biblioteca',
    badge: 'Foros · Mi biblioteca',
    title: 'Compartí apuntes y resolvé dudas',
    description:
      'Participá en los foros de cada materia y cátedra con fórmulas y adjuntos. Guardá las mejores publicaciones o subí tu material a Mi biblioteca.',
    highlights: ['Foros por materia y cátedra', 'Apuntes y enlaces siempre a mano'],
    visual: (
      <div className="wt-preview-forums" aria-hidden="true">
        <div className="wt-card-mini wt-forum-mock">
          <div className="wt-forum-mock__head">
            <span className="wt-mini-pill wt-mini-pill--green">Algoritmos II</span>
            <span className="wt-mini-pill wt-mini-pill--indigo">+24 útiles</span>
          </div>
          <p className="wt-forum-mock__title">Resumen 1er Parcial + ejercicios resueltos</p>
          <div className="wt-forum-mock__meta">
            <span className="wt-forum-mock__tag">Cátedra Méndez</span>
            <span>6 respuestas · PDF</span>
          </div>
        </div>

        <div className="wt-library-mock">
          <div className="wt-library-mock__item">
            <span className="wt-library-mock__icon">
              <HomeIcon name="bookmark" size={15} />
            </span>
            <div>
              <strong>Guía resuelta TDA</strong>
              <small>Guardado del foro</small>
            </div>
          </div>
          <div className="wt-library-mock__item">
            <span className="wt-library-mock__icon wt-library-mock__icon--green">
              <HomeIcon name="file" size={15} />
            </span>
            <div>
              <strong>Mis apuntes de Álgebra</strong>
              <small>Documento propio</small>
            </div>
          </div>
        </div>
      </div>
    ),
  },
  {
    id: 'comunidad-vida',
    badge: 'Conexiones · Vida universitaria',
    title: 'Conectá y movete por la facultad',
    description:
      'Encontrá compañeros afines y chateá por Mensajes. En Vida universitaria tenés reviews de cátedras, grupos de trabajo, cambios de comisión y el mapa por pisos.',
    highlights: ['Matches, chat y grupos de TP', 'Reviews, intercambios 1x1 y mapa'],
    visual: (
      <div className="wt-preview-community" aria-hidden="true">
        <div className="wt-community-tile">
          <span className="wt-community-tile__icon wt-community-tile__icon--emerald">
            <HomeIcon name="people" size={17} />
          </span>
          <div>
            <strong>Conexiones y Chat</strong>
            <span>Compañeros con tus intereses</span>
          </div>
        </div>

        <div className="wt-community-tile">
          <span className="wt-community-tile__icon wt-community-tile__icon--warm">
            <HomeIcon name="message" size={17} />
          </span>
          <div>
            <strong>Reviews de cátedras</strong>
            <span>Opiniones reales antes de anotarte</span>
          </div>
        </div>

        <div className="wt-community-tile">
          <span className="wt-community-tile__icon wt-community-tile__icon--indigo">
            <HomeIcon name="swap" size={17} />
          </span>
          <div>
            <strong>Grupos y Comisiones</strong>
            <span>Armá grupo o cambiá de curso</span>
          </div>
        </div>

        <div className="wt-community-tile">
          <span className="wt-community-tile__icon wt-community-tile__icon--blue">
            <HomeIcon name="map-pin" size={17} />
          </span>
          <div>
            <strong>Mapa Paseo Colón</strong>
            <span>Aulas y espacios piso por piso</span>
          </div>
        </div>
      </div>
    ),
  },
  {
    id: 'asistente-fiuba',
    badge: 'Asistente académico',
    title: 'Tu asistente, siempre disponible',
    description:
      'Si necesitás ayuda para encontrar una sección o consultar información de FIUBA Connect, abrí el botón verde en la esquina inferior derecha.',
    highlights: ['Accesible desde cualquier pantalla', 'Respuestas con enlaces directos'],
    visual: (
      <div className="wt-preview-assistant" aria-hidden="true">
        <div className="wt-chat-mock">
          <div className="wt-chat-bubble wt-chat-bubble--user">
            ¿Dónde veo las fechas de exámenes y correlativas?
          </div>
          <div className="wt-chat-bubble wt-chat-bubble--bot">
            Podés revisar fechas académicas en <strong>Agenda</strong> y tus correlativas en{' '}
            <strong>Situación académica</strong>.
            <div>
              <span className="wt-chat-bubble__source">
                <HomeIcon name="arrow-right" size={11} />
                Ir a Situación académica
              </span>
            </div>
          </div>
        </div>

        <div className="wt-fab-mock">
          <HomeIcon name="sparkle" size={22} />
        </div>
      </div>
    ),
  },
];

interface WelcomeTutorialModalProps {
  firstName?: string;
  onClose: () => void;
}

export default function WelcomeTutorialModal({ firstName, onClose }: WelcomeTutorialModalProps) {
  const [stepIndex, setStepIndex] = useState(0);
  const nextBtnRef = useRef<HTMLButtonElement>(null);
  const dialogRef = useModalDialog(nextBtnRef);

  const totalSteps = TUTORIAL_STEPS.length;
  const currentStep = TUTORIAL_STEPS[stepIndex];
  const isFirst = stepIndex === 0;
  const isLast = stepIndex === totalSteps - 1;
  const progressPercent = ((stepIndex + 1) / totalSteps) * 100;

  function goPrev() {
    setStepIndex((prev) => Math.max(0, prev - 1));
  }

  function goNext() {
    if (isLast) {
      onClose();
      return;
    }
    setStepIndex((prev) => Math.min(totalSteps - 1, prev + 1));
  }

  return (
    <dialog
      ref={dialogRef}
      className="wt-modal"
      aria-labelledby="welcome-tutorial-title"
      aria-describedby="welcome-tutorial-desc"
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onClick={(event) => {
        if (event.target === dialogRef.current) {
          onClose();
        }
      }}
      onKeyDown={(event) => {
        if (event.key === 'ArrowRight' && !isLast) {
          event.preventDefault();
          goNext();
        } else if (event.key === 'ArrowLeft' && !isFirst) {
          event.preventDefault();
          goPrev();
        }
      }}
    >
      <header className="wt-modal__header">
        <div className="wt-modal__brand">
          <span className="wt-modal__logo" aria-hidden="true">
            F
          </span>
          <div className="wt-modal__step-meta">
            <span className="wt-modal__eyebrow">
              Guía rápida · Paso {stepIndex + 1} de {totalSteps}
            </span>
            <span className="wt-modal__greeting">
              {firstName
                ? `¡Bienvenido/a a FIUBA Connect, ${firstName}!`
                : '¡Bienvenido/a a FIUBA Connect!'}
            </span>
          </div>
        </div>

        <button
          type="button"
          className="wt-modal__close"
          onClick={onClose}
          aria-label="Cerrar tutorial"
          title="Cerrar tutorial"
        >
          <HomeIcon name="close" size={18} />
        </button>
      </header>

      <div className="wt-progress-bar" aria-hidden="true">
        <div className="wt-progress-bar__fill" style={{ width: `${progressPercent}%` }} />
      </div>

      <div className="wt-modal__body">
        <div className="wt-slide" key={currentStep.id}>
          <div className="wt-stage">{currentStep.visual}</div>

          <div className="wt-copy">
            <span className="wt-copy__badge">{currentStep.badge}</span>
            <h2 id="welcome-tutorial-title" className="wt-copy__title">
              {currentStep.title}
            </h2>
            <p id="welcome-tutorial-desc" className="wt-copy__desc">
              {currentStep.description}
            </p>
            <ul className="wt-highlights">
              {currentStep.highlights.map((item) => (
                <li key={item}>
                  <CheckIcon size={15} />
                  <span>{item}</span>
                </li>
              ))}
            </ul>
          </div>
        </div>
      </div>

      <footer className="wt-modal__footer">
        {!isLast ? (
          <button type="button" className="wt-skip-btn" onClick={onClose}>
            Omitir tutorial
          </button>
        ) : (
          <span aria-hidden="true" />
        )}

        <div className="wt-dots" role="tablist" aria-label="Pasos del tutorial">
          {TUTORIAL_STEPS.map((step, index) => (
            <button
              key={step.id}
              type="button"
              role="tab"
              aria-selected={index === stepIndex}
              aria-label={`Ir al paso ${index + 1}: ${step.title}`}
              className={`wt-dot${index === stepIndex ? ' wt-dot--active' : ''}`}
              onClick={() => setStepIndex(index)}
            />
          ))}
        </div>

        <div className="wt-nav-actions">
          {!isFirst && (
            <button type="button" className="wt-btn-secondary" onClick={goPrev}>
              <HomeIcon name="arrow-left" size={15} />
              <span>Anterior</span>
            </button>
          )}
          <button ref={nextBtnRef} type="button" className="wt-btn-primary" onClick={goNext}>
            <span>{isLast ? 'Empezar a usar FIUBA Connect' : 'Siguiente'}</span>
            {isLast ? <CheckIcon size={16} /> : <HomeIcon name="arrow-right" size={15} />}
          </button>
        </div>
      </footer>
    </dialog>
  );
}
