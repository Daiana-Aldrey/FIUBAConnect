import { useCallback, useEffect, useRef, useState } from 'react';
import { useAutoDismiss } from '../../hooks/useAutoDismiss';
import type { ExchangeGateway } from './gateway';
import type { ExchangeData, NewExchangeRequest } from './model';

export function useExchange(gateway?: ExchangeGateway) {
  const [data, setData] = useState<ExchangeData | null>(null);
  const [phase, setPhase] = useState<'unavailable' | 'loading' | 'ready' | 'error'>(gateway ? 'loading' : 'unavailable');
  const [error, setError] = useState('');
  const [actionError, setActionError] = useAutoDismiss('', 4000);
  const [publishError, setPublishError] = useState('');
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  const pending = useRef(false);
  useEffect(() => {
    let active = true;
    setData(null);
    setError('');
    setActionError('');
    setPublishError('');
    if (!gateway) { setPhase('unavailable'); return; }
    setPhase('loading');
    gateway.load().then(result => {
      if (active) { setData(result); setPhase('ready'); }
    }).catch(() => {
      if (active) { setPhase('error'); setError('No pudimos cargar tus solicitudes. Intentá de nuevo.'); }
    });
    return () => { active = false; };
  }, [gateway, revision, setActionError]);

  async function perform(operation: () => Promise<ExchangeData>, onError: (message: string) => void) {
    if (!gateway || phase !== 'ready' || pending.current) return false;
    pending.current = true;
    setBusy(true); setError(''); setActionError(''); setPublishError('');
    try {
      const result = await operation();
      setData(result);
      return true;
    } catch (err) {
      onError(err instanceof Error && err.message ? err.message : 'No pudimos guardar el cambio. Intentá de nuevo.');
      return false;
    } finally { pending.current = false; setBusy(false); }
  }
  const publish = (request: NewExchangeRequest) => gateway ? perform(() => gateway.publish(request), setPublishError) : Promise.resolve(false);
  const cancel = (id: string) => gateway ? perform(() => gateway.cancel(id), setActionError) : Promise.resolve(false);
  const cancelMany = (ids: string[]) => gateway
    ? perform(async () => {
        let latest: ExchangeData | null = null;
        for (const id of ids) {
          latest = await gateway.cancel(id);
        }
        return latest ?? (await gateway.load());
      }, setActionError)
    : Promise.resolve(false);
  const respond = (id: string, decision: 'accept' | 'reject') => gateway ? perform(() => gateway.respond(id, decision), setActionError) : Promise.resolve(false);
  const clearPublishError = useCallback(() => setPublishError(''), []);
  return { data, phase, error, actionError, publishError, clearPublishError, busy, publish, cancel, cancelMany, respond, retry: () => setRevision(value => value + 1) };
}
