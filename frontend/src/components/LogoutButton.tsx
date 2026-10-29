import { useState } from 'react';
import { logout } from '../api/auth';

/** Cierra la sesión y vuelve al login. */
export default function LogoutButton({ className }: { className?: string }) {
  const [loggingOut, setLoggingOut] = useState(false);
  const [error, setError] = useState(false);

  const handleLogout = async () => {
    setLoggingOut(true);
    setError(false);
    try {
      await logout();
      // Recarga completa para que no quede en memoria nada del usuario anterior
      window.location.assign('/');
    } catch {
      setError(true);
      setLoggingOut(false);
    }
  };

  return (
    <button
      type="button"
      className={className}
      onClick={handleLogout}
      disabled={loggingOut}
      title={error ? 'No se pudo cerrar la sesión. Intentá de nuevo.' : undefined}
    >
      {loggingOut ? 'Cerrando sesión…' : error ? 'Reintentar cerrar sesión' : 'Cerrar sesión'}
    </button>
  );
}
