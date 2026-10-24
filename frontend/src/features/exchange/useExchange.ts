import { useEffect, useRef, useState } from 'react';
import type { ExchangeGateway } from './gateway';
import type { ExchangeData, NewExchangeRequest } from './model';

export function useExchange(gateway?: ExchangeGateway) {
  const [data, setData] = useState<ExchangeData | null>(null);
  const [phase, setPhase] = useState<'unavailable' | 'loading' | 'ready' | 'error'>(gateway ? 'loading' : 'unavailable');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  const pending = useRef(false);
  useEffect(() => {
    let active = true;
    setData(null);
    setError('');
    if (!gateway) { setPhase('unavailable'); return; }
    setPhase('loading');
    gateway.load().then(result => {
      if (active) { setData(result); setPhase('ready'); }
    }).catch(() => {
      if (active) { setPhase('error'); setError('No pudimos cargar tus solicitudes. Intentá de nuevo.'); }
    });
    return () => { active = false; };
  }, [gateway, revision]);

  async function perform(operation: () => Promise<ExchangeData>) {
    if (!gateway || phase !== 'ready' || pending.current) return false;
    pending.current = true;
    setBusy(true); setError('');
    try {
      const result = await operation();
      setData(result);
      return true;
    } catch {
      setError('No pudimos guardar el cambio. Intentá de nuevo.');
      return false;
    } finally { pending.current = false; setBusy(false); }
  }
  const publish = (request: NewExchangeRequest) => gateway ? perform(() => gateway.publish(request)) : Promise.resolve(false);
  const cancel = (id: string) => gateway ? perform(() => gateway.cancel(id)) : Promise.resolve(false);
  const respond = (id: string, decision: 'accept' | 'reject') => gateway ? perform(() => gateway.respond(id, decision)) : Promise.resolve(false);
  return { data, phase, error, busy, publish, cancel, respond, retry: () => setRevision(value => value + 1) };
}
