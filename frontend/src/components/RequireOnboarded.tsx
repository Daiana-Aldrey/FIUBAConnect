import { useEffect, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { fetchCurrentUser } from '../api/auth';

type Status = 'loading' | 'anonymous' | 'pending' | 'onboarded';

/**
 * Deja pasar solo a usuarios logueados que completaron el onboarding.
 * Sin sesión vuelve al login, con onboarding pendiente, al primer paso.
 */
export default function RequireOnboarded({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>('loading');

  useEffect(() => {
    fetchCurrentUser()
      .then((user) => {
        if (!user) setStatus('anonymous');
        else setStatus(user.onboardingCompleted ? 'onboarded' : 'pending');
      })
      .catch(() => setStatus('anonymous'));
  }, []);

  if (status === 'loading') return null;
  if (status === 'anonymous') return <Navigate to="/" replace />;
  if (status === 'pending') return <Navigate to="/onboarding/datos-personales" replace />;
  return <>{children}</>;
}
