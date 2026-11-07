import { useEffect, useState } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { fetchCurrentUser, type CurrentUser } from '../api/auth';

type SessionState =
  | { status: 'loading' | 'error' }
  | { status: 'ready'; user: CurrentUser | null };

/** Control de navegación; la autorización de cada API sigue a cargo del backend. */
export default function RequireSession({ onboarding }: { onboarding: 'pending' | 'completed' }) {
  const location = useLocation();
  const [state, setState] = useState<SessionState>({ status: 'loading' });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    fetchCurrentUser(controller.signal)
      .then(user => {
        if (!controller.signal.aborted) setState({ status: 'ready', user });
      })
      .catch(() => {
        if (!controller.signal.aborted) setState({ status: 'error' });
      });
    return () => controller.abort();
  }, [attempt]);

  if (state.status !== 'ready') {
    return (
      <main className="session-status">
        {state.status === 'loading' ? <p role="status">Verificando tu sesión…</p> : (
          <div className="inline-error-message" role="alert" style={{ maxWidth: 420, margin: '24px auto', textAlign: 'center' }}>
            <h2 style={{ margin: '0 0 8px', fontSize: 18, color: 'inherit' }}>No pudimos verificar tu sesión</h2>
            <p style={{ margin: '0 0 16px', color: 'inherit' }}>Revisá tu conexión e intentá de nuevo.</p>
            <button className="btn btn--primary" type="button" onClick={() => {
              setState({ status: 'loading' });
              setAttempt(value => value + 1);
            }}>Reintentar</button>
          </div>
        )}
      </main>
    );
  }

  if (!state.user) {
    if (location.pathname !== '/') {
      sessionStorage.setItem('fiuba-connect-return-to', `${location.pathname}${location.search}${location.hash}`);
    }
    return <Navigate to="/" replace />;
  }
  if (onboarding === 'pending' && state.user.onboardingCompleted) return <Navigate to="/home" replace />;
  if (onboarding === 'completed' && !state.user.onboardingCompleted) return <Navigate to="/onboarding/avatar" replace />;
  return <Outlet />;
}
