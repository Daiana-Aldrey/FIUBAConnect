import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { AlertIcon, LockIcon, MailIcon } from '../components/Icons';
import { fetchCurrentUser, GOOGLE_LOGIN_URL, loginErrorMessage } from '../api/auth';
import '../styles/login.css';

type Status = 'loading' | 'anonymous' | 'error';

/**
 * Paso 1: ingreso con la cuenta institucional (OAuth con Google).
 * - Sin sesión: muestra el botón para ingresar.
 * - Con sesión: redirige al home o al siguiente paso del onboarding.
 * - Si el backend rechazó el login, vuelve con ?error=... y se muestra el motivo.
 */
export default function LoginStep() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [status, setStatus] = useState<Status>('loading');

  const errorMessage = loginErrorMessage(searchParams.get('error'));
  const returnTo = getSafeReturnPath();

  useEffect(() => {
    fetchCurrentUser()
      .then((current) => {
        if (!current) {
          setStatus('anonymous');
          return;
        }
        if (returnTo) sessionStorage.removeItem('fiuba-connect-return-to');
        navigate(current.onboardingCompleted ? returnTo ?? '/home' : '/onboarding/datos-personales', { replace: true });
      })
      .catch(() => setStatus('error'));
  }, [navigate]);
  
  return (
    <OnboardingLayout currentStep={1} completedSteps={0} hideUpcomingSteps className="onboarding--login">
      <section className="login-card">
        <span className="badge">Cuenta verificada FIUBA</span>
        <h2 className="title">Empecemos por tu cuenta</h2>
        <p className="lead">
          Usá tu cuenta institucional para acceder a tu información académica y mantener segura la
          comunidad.
        </p>

        {errorMessage && (
          <div className="notice notice--error" role="alert">
            <AlertIcon size={20} />
            <span>{errorMessage}</span>
          </div>
        )}

        {status === 'loading' && <p className="muted">Verificando tu sesión…</p>}

        {status === 'error' && (
          <div className="toast-notification toast-notification--error" role="alert">
            <AlertIcon size={20} />
            <span>No pudimos conectarnos con el servidor. ¿Está levantado el backend?</span>
          </div>
        )}

        {status === 'anonymous' && (
          <div className="login-card__action">
            <span className="field-label">Correo institucional</span>
            <a className="btn btn--outline btn--block" href={GOOGLE_LOGIN_URL}>
              <MailIcon />
              Ingresar con mi cuenta @fi.uba.ar
            </a>
          </div>
        )}

        <div className="notice notice--subtle">
          <LockIcon size={18} />
          <span>Solo usamos tu correo para validar que pertenecés a FIUBA.</span>
        </div>
      </section>
    </OnboardingLayout>
  );
}

function getSafeReturnPath(): string | null {
  const value = sessionStorage.getItem('fiuba-connect-return-to');
  if (!value || !value.startsWith('/') || value.startsWith('//')) return null;
  return value;
}
