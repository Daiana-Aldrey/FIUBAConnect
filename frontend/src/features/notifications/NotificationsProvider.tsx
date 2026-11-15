import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';

/** Cada cuánto se consulta el contador de no leídas mientras la pestaña está visible. */
const POLL_INTERVAL_MS = 10_000;

interface NotificationsContextValue {
  /** Cantidad de notificaciones sin leer (la comparten la campana y la página). */
  unreadCount: number;
  /**
   * Sube cada vez que las notificaciones cambiaron: llegó algo nuevo según el servidor
   * o una vista avisó con `publishChange`. Las vistas con listas la usan para recargar.
   */
  version: number;
  /** Actualiza el contador localmente, sin pedir nada al servidor. */
  setUnreadCount: (update: number | ((current: number) => number)) => void;
  /** Avisa a las demás vistas que algo cambió. Devuelve la versión nueva, para que quien avisa la ignore. */
  publishChange: () => number;
  /** Vuelve a consultar el contador ya mismo. */
  refresh: () => void;
}

const NotificationsContext = createContext<NotificationsContextValue>({
  unreadCount: 0,
  version: 0,
  setUnreadCount: () => undefined,
  publishChange: () => 0,
  refresh: () => undefined,
});

function parseCount(data: unknown): number {
  if (typeof data === 'number') return data;
  if (data && typeof (data as { count?: unknown }).count === 'number') return (data as { count: number }).count;
  return 0;
}

/**
 * Único polling de notificaciones de la app: pide solo el contador, se pausa con la pestaña
 * oculta y, cuando el contador cambia en el servidor, sube `version` para que las listas abiertas se recarguen.
 */
export function NotificationsProvider({ children }: { children: ReactNode }) {
  const [unreadCount, setUnreadCountState] = useState(0);
  const [version, setVersion] = useState(0);
  const countRef = useRef(0);
  const versionRef = useRef(0);
  const inFlight = useRef(false);

  const setUnreadCount = useCallback((update: number | ((current: number) => number)) => {
    const next = Math.max(0, typeof update === 'function' ? update(countRef.current) : update);
    countRef.current = next;
    setUnreadCountState(next);
  }, []);

  const publishChange = useCallback(() => {
    versionRef.current += 1;
    setVersion(versionRef.current);
    return versionRef.current;
  }, []);

  const poll = useCallback(() => {
    if (inFlight.current || document.hidden) return;
    inFlight.current = true;
    fetch('/api/notifications/unread-count', { credentials: 'include', headers: { Accept: 'application/json' } })
      .then(res => (res.ok ? res.json() : null))
      .then(data => {
        if (data === null) return;
        const next = parseCount(data);
        if (next !== countRef.current) {
          setUnreadCount(next);
          publishChange();
        }
      })
      .catch(() => undefined)
      .finally(() => { inFlight.current = false; });
  }, [publishChange, setUnreadCount]);

  useEffect(() => {
    poll();
    const interval = window.setInterval(poll, POLL_INTERVAL_MS);
    const onVisibility = () => { if (!document.hidden) poll(); };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [poll]);

  const value = useMemo(
    () => ({ unreadCount, version, setUnreadCount, publishChange, refresh: poll }),
    [unreadCount, version, setUnreadCount, publishChange, poll],
  );

  return <NotificationsContext.Provider value={value}>{children}</NotificationsContext.Provider>;
}

export function useNotifications() {
  return useContext(NotificationsContext);
}
