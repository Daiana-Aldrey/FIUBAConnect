import { useEffect, useState } from 'react';

interface RemoteState<T> { url: string | null; data?: T; loading: boolean; error: string }

// Cada consulta cancela la anterior; opcionalmente conserva los datos previos para evitar parpadeos al cambiar filtros.
export function useApiResource<T>(url: string | null, options?: { keepPreviousData?: boolean }) {
  const keepPrevious = Boolean(options?.keepPreviousData);
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState<RemoteState<T>>({ url: null, loading: false, error: '' });
  useEffect(() => {
    if (!url) { setState({ url, loading: false, error: '' }); return; }
    const controller = new AbortController();
    setState(prev => ({
      url,
      data: keepPrevious ? prev.data : undefined,
      loading: true,
      error: '',
    }));
    fetch(url, { signal: controller.signal, credentials: 'include', headers: { Accept: 'application/json' } })
      .then(async response => {
        if (!response.ok) throw new Error(response.status === 401
          ? 'Tu sesión venció. Volvé a iniciar sesión.' : 'No pudimos cargar la información. Intentá nuevamente.');
        return response.json() as Promise<T>;
      })
      .then(data => { if (!controller.signal.aborted) setState({ url, data, loading: false, error: '' }); })
      .catch(error => {
        if (!controller.signal.aborted) setState({ url, loading: false, error: error instanceof Error ? error.message : 'No pudimos cargar la información.' });
      });
    return () => controller.abort();
  }, [url, attempt, keepPrevious]);
  const active = state.url === url
    ? state
    : { loading: Boolean(url), error: '', data: keepPrevious && url ? state.data : undefined };
  return { ...active, retry: () => setAttempt(value => value + 1) };
}
