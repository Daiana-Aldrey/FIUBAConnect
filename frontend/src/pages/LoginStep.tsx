import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { AlertIcon, ArrowRightIcon, CheckIcon, LockIcon, MailIcon } from '../components/Icons';
import { fetchCurrentUser, GOOGLE_LOGIN_URL, loginErrorMessage, type CurrentUser } from '../api/auth';

type Status = 'loading' | 'anonymous' | 'authenticated' | 'error';

/**
 * Paso 1: ingreso con la cuenta institucional (OAuth con Google).
 * - Sin sesión: muestra el botón para ingresar.
 * - Con sesión: muestra la cuenta validada y habilita "Continuar".
 * - Si el backend rechazó el login, vuelve con ?error=... y se muestra el motivo.
 */
export default function LoginStep() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [status, setStatus] = useState<Status>('loading');
  const [user, setUser] = useState<CurrentUser | null>(null);

  const errorMessage = loginErrorMessage(searchParams.get('error'));

  useEffect(() => {
    fetchCurrentUser()
      .then((current) => {
        setUser(current);
        setStatus(current ? 'authenticated' : 'anonymous');
      })
      .catch(() => setStatus('error'));
  }, []);

  const loggedIn = status === 'authenticated' && user !== null;

  const footer = (
    <button
      type="button"
      className="btn btn--primary"
      disabled={!loggedIn}
      onClick={() => navigate('/onboarding/avatar')}
    >
      <ArrowRightIcon />
      Continuar
    </button>
  );

  return (
    <OnboardingLayout currentStep={1} completedSteps={loggedIn ? 1 : 0} footer={footer}>
      <span className="badge">Cuenta verificada FIUBA</span>
      <h2 className="title">Empecemos por tu cuenta</h2>
      <p className="lead">
        Usá tu cuenta institucional para acceder a tu información académica y mantener segura la
        comunidad.
      </p>

      {errorMessage && !loggedIn && (
        <div className="notice notice--error" role="alert">
          <AlertIcon />
          <span>{errorMessage}</span>
        </div>
      )}

      {status === 'loading' && <p className="muted">Verificando tu sesión…</p>}

      {status === 'error' && (
        <div className="notice notice--error" role="alert">
          <AlertIcon />
          <span>No pudimos conectarnos con el servidor. ¿Está levantado el backend?</span>
        </div>
      )}

      {status === 'anonymous' && (
        <>
          <label className="field-label">Correo institucional</label>
          <a className="btn btn--outline btn--block" href={GOOGLE_LOGIN_URL}>
            <MailIcon />
            Ingresar con mi cuenta @fi.uba.ar
          </a>
        </>
      )}

      {loggedIn && (
        <>
          <label className="field-label">Correo institucional</label>
          <div className="account">
            <span className="account__check">
              <CheckIcon />
            </span>
            <span>
              <span className="account__email">{user.email}</span>
              <span className="account__name">{user.name}</span>
            </span>
          </div>
        </>
      )}

      <div className="notice">
        <LockIcon />
        <span>Solo usamos tu correo para validar que pertenecés a FIUBA.</span>
      </div>
    </OnboardingLayout>
  );
}
