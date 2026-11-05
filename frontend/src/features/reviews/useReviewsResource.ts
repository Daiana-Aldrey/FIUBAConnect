import { useEffect, useState } from 'react';

interface RemoteState<T> { url: string | null; data?: T; loading: boolean; error: string }

// Cada consulta cancela la anterior y oculta sus datos al cambiar los filtros.
export function useReviewsResource<T>(url: string | null) {
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState<RemoteState<T>>({ url: null, loading: false, error: '' });
  useEffect(() => {
    if (!url) { setState({ url, loading: false, error: '' }); return; }
    const controller = new AbortController();
    setState({ url, loading: true, error: '' });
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
  }, [url, attempt]);
  return { ...(state.url === url ? state : { loading: Boolean(url), error: '', data: undefined }), retry: () => setAttempt(value => value + 1) };
}
