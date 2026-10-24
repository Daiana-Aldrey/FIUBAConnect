import { Link } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import RequestForm from '../features/exchange/RequestForm';
import RequestList from '../features/exchange/RequestList';
import type { ExchangeGateway } from '../features/exchange/gateway';
import { useExchange } from '../features/exchange/useExchange';
import '../styles/connections.css';
import '../styles/exchange.css';

export default function ExchangePage({ gateway }: { gateway?: ExchangeGateway }) {
  const { data, phase, error, busy, publish, retry } = useExchange(gateway);
  return <div className="exchange-page">
    <Link className="connections-back" to="/conexiones"><HomeIcon name="chevron-left" size={16} />Conexiones</Link>
    <header className="exchange-heading"><p className="exchange-eyebrow">Intercambio 1x1</p><h1>Cambio de comisión</h1><p>Encontrá a alguien que busque el cambio inverso al tuyo.</p></header>
    {phase === 'unavailable' && <p className="exchange-availability">La publicación de solicitudes todavía no está disponible. Las materias y comisiones aparecerán acá cuando se habilite.</p>}
    {phase === 'loading' && <p role="status" className="exchange-availability">Cargando materias y solicitudes…</p>}
    {error && <div className="exchange-error" role="alert">{error}{phase === 'error' && <button className="exchange-button" onClick={retry}>Reintentar</button>}</div>}
    <RequestForm subjects={data?.subjects ?? []} requests={data?.requests ?? []} available={phase === 'ready'} busy={busy} onPublish={publish} />
    <RequestList requests={data?.requests ?? []} available={phase === 'ready'} />
  </div>;
}
