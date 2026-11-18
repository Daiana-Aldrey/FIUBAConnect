import { useEffect, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { fetchCurrentUser, getCachedCurrentUser } from '../api/auth';
import { fetchPersonalProfile } from '../api/profile';

type Status = 'loading' | 'anonymous' | 'missing' | 'allowed' | 'finished' | 'error';

export default function RequirePersonalData({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>('loading');

  useEffect(() => {
    let active = true;

    async function checkProfile() {
      try {
        const user = getCachedCurrentUser() ?? (await fetchCurrentUser());

        if (!active) return;

        if (!user) {
          setStatus('anonymous');
          return;
        }

        if (user.onboardingCompleted) {
          setStatus('finished');
          return;
        }

        const profile = await fetchPersonalProfile();

        if (!active) return;

        const valid =
          (profile.firstName?.trim().length ?? 0) >= 3 &&
          (profile.lastName?.trim().length ?? 0) >= 3 &&
          Boolean(profile.career?.code);

        setStatus(valid ? 'allowed' : 'missing');
      } catch {
        if (active) setStatus('error');
      }
    }

    void checkProfile();

    return () => {
      active = false;
    };
  }, []);

  if (status === 'loading') return null;
  if (status === 'anonymous') return <Navigate to="/" replace />;
  if (status === 'missing') {
    return <Navigate to="/onboarding/datos-personales" replace />;
  }
  if (status === 'finished') return <Navigate to="/home" replace />;
  if (status === 'error') {
    return (
      <div style={{ padding: 24, maxWidth: 480, margin: '40px auto' }}>
        <p className="inline-error-message" role="alert">No se pudieron verificar tus datos. Recargá la página.</p>
      </div>
    );
  }

  return <>{children}</>;
}
