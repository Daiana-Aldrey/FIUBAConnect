import type { ReactNode } from 'react';
import { CheckIcon } from './Icons';
import LogoutButton from './LogoutButton';
import logoFull from '../assets/brand/logo-full.png';

const STEPS = [
  { title: 'Cuenta institucional', subtitle: 'Validá tu identidad FIUBA' },
  { title: 'Tu avatar', subtitle: 'Personalizá tu perfil' },
  { title: 'Tus intereses', subtitle: 'Descubrí tu comunidad' },
];

interface Props {
  currentStep: number;
  completedSteps: number;
  children: ReactNode;
  footer?: ReactNode;
  hideUpcomingSteps?: boolean;
  /** Clase extra para que cada paso pueda acotar sus estilos. */
  className?: string;
  /** Muestra "Cerrar sesión" (solo en pasos con sesión iniciada). */
  showLogout?: boolean;
}

export default function OnboardingLayout({
  currentStep,
  completedSteps,
  children,
  footer,
  hideUpcomingSteps = false,
  className,
  showLogout = false,
}: Props) {
  const visibleSteps = hideUpcomingSteps ? STEPS.slice(0, currentStep) : STEPS;

  return (
    <div className={className ? `onboarding ${className}` : 'onboarding'}>
      <aside className="onboarding__aside">
        <div className="aside__top">
          <img className="aside__logo" src={logoFull} alt="FIUBA Connect" />
          {showLogout && <LogoutButton className="aside__logout" />}
        </div>

        <div className="aside__intro">
          <p className="eyebrow eyebrow--light">Primeros pasos</p>
          <h1 className="aside__title">Tu vida académica, mejor conectada.</h1>
          <p className="aside__text">
            Configurá tu espacio para recibir información y conexiones relevantes.
          </p>
        </div>

        <ol className="stepper">
          {visibleSteps.map((step, index) => {
            const number = index + 1;
            const done = number <= completedSteps;
            const active = number === currentStep;
            const state = done ? 'done' : active ? 'active' : 'pending';
            return (
              <li key={step.title} className={`stepper__item stepper__item--${state}`}>
                <span className="stepper__dot">{done ? <CheckIcon /> : number}</span>
                <span>
                  <span className="stepper__title">{step.title}</span>
                  <span className="stepper__subtitle">{step.subtitle}</span>
                </span>
              </li>
            );
          })}
        </ol>

        {!hideUpcomingSteps && (
          <p className="aside__footer">
            Paso {currentStep} de {STEPS.length}
          </p>
        )}
      </aside>

      <main className="onboarding__main">
        <div className="onboarding__content">{children}</div>
        {footer && <footer className="onboarding__footer">{footer}</footer>}
      </main>
    </div>
  );
}