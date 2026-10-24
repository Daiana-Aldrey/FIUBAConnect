import { Link } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import '../styles/connections.css';

export default function ExchangePage() {
  return <section className="connections-page">
    <Link className="connections-back" to="/conexiones"><HomeIcon name="chevron-left" size={16} />Conexiones</Link>
    <p className="connections-eyebrow">Intercambio 1x1</p>
    <h1>Cambio de comisión</h1>
    <p className="connections-intro">Encontrá a alguien que busque el cambio inverso al tuyo.</p>
  </section>;
}
