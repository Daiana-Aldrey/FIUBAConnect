import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { AlertIcon, LockIcon, MailIcon } from '../components/Icons';
import { clearUserLocalStorage, fetchCurrentUser, googleLoginUrl, loginErrorMessage } from '../api/auth';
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

  const errorCode = searchParams.get('error');
  const errorMessage = loginErrorMessage(errorCode);
  const returnTo = getSafeReturnPath();

  useEffect(() => {
    let active = true;

    function verifySession() {
      if (errorCode) {
        clearUserLocalStorage();
        setStatus('anonymous');
        return;
      }
      setStatus('loading');
      fetchCurrentUser()
        .then((current) => {
          if (!active) return;
          if (!current) {
            setStatus('anonymous');
            return;
          }
          if (returnTo) sessionStorage.removeItem('fiuba-connect-return-to');
          // Sin replace para que retroceder desde onboarding vuelva a "/" y no al selector de Google.
          navigate(current.onboardingCompleted ? returnTo ?? '/home' : '/onboarding/datos-personales');
        })
        .catch(() => {
          if (active) setStatus('error');
        });
    }

    verifySession();
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) verifySession();
    };
    window.addEventListener('pageshow', onPageShow);
    return () => {
      active = false;
      window.removeEventListener('pageshow', onPageShow);
    };
  }, [navigate, errorCode, returnTo]);
  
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
          <div className="notice notice--error" role="alert">
            <AlertIcon size={20} />
            <span>No pudimos conectarnos con el servidor. ¿Está levantado el backend?</span>
          </div>
        )}

        {status === 'anonymous' && (
          <div className="login-card__action">
            <span className="field-label">Correo institucional</span>
            <a className="btn btn--outline btn--block" href={googleLoginUrl()}>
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
