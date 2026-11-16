import PageHeading from '../components/PageHeading';
import { useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import RequestForm from '../features/exchange/RequestForm';
import RequestList from '../features/exchange/RequestList';
import MatchPanel from '../features/exchange/MatchPanel';
import type { ExchangeGateway } from '../features/exchange/gateway';
import type { NewExchangeRequest } from '../features/exchange/model';
import { useExchange } from '../features/exchange/useExchange';
import '../styles/connections.css';
import '../styles/exchange.css';

export default function ExchangePage({ gateway }: { gateway?: ExchangeGateway }) {
  const { data, phase, error, busy, publish, cancel, respond, retry } = useExchange(gateway);
  const [selectedId, setSelectedId] = useState<string>();
  const [message, setMessage] = useState('');
  const detailRef = useRef<HTMLDivElement>(null);
  const selected = data?.requests.find(request => request.id === selectedId)
    ?? data?.requests.find(request => request.status === 'matched') ?? data?.requests[0];
  async function onPublish(request: NewExchangeRequest) {
    setMessage('');
    const saved = await publish(request);
    if (saved) setMessage('Solicitud publicada. Podés consultar su estado en Mis solicitudes.');
    return saved;
  }
  async function onCancel(id: string) {
    setMessage('');
    const saved = await cancel(id);
    if (saved) setMessage('Solicitud cancelada.');
    return saved;
  }
  async function onRespond(id: string, decision: 'accept' | 'reject') {
    setMessage('');
    if (await respond(id, decision)) setMessage('Respuesta guardada. El estado de la solicitud está actualizado.');
  }
  function onSelect(id: string) {
    setSelectedId(id);
    detailRef.current?.focus();
  }
  return <div className="exchange-page">
    <Link className="connections-back" to="/vida-universitaria"><HomeIcon name="chevron-left" size={16} />Vida universitaria</Link>
    <header className="exchange-heading"><PageHeading eyebrow="Intercambio 1x1" title="Cambio de comisión" description="Encontrá a alguien que busque el cambio inverso al tuyo." /></header>
    {phase === 'unavailable' && <p className="exchange-availability">La publicación de solicitudes todavía no está disponible. Las materias y comisiones aparecerán acá cuando se habilite.</p>}
    {phase === 'loading' && <p role="status" className="exchange-availability">Cargando materias y solicitudes…</p>}
    {error && <div className="exchange-error" role="alert">{error}{phase === 'error' && <button className="exchange-button" onClick={retry}>Reintentar</button>}</div>}
    <div className="exchange-feedback" role="status">{message}</div>
    <div className="exchange-grid">
      <RequestForm subjects={data?.subjects ?? []} requests={data?.requests ?? []} available={phase === 'ready'} busy={busy} onPublish={onPublish} />
      <div ref={detailRef} tabIndex={-1} className="exchange-detail" aria-label="Detalle de la solicitud seleccionada">
        <MatchPanel request={selected} subject={data?.subjects.find(subject => subject.id === selected?.subjectId)}
          contact={selected?.status === 'accepted' && selected.myAcceptance && selected.peerAcceptance ? selected.contact : undefined}
          busy={busy} onRespond={onRespond} />
      </div>
    </div>
    <RequestList requests={data?.requests ?? []} available={phase === 'ready'} selectedId={selected?.id} busy={busy} onSelect={onSelect} onCancel={onCancel} />
  </div>;
}
