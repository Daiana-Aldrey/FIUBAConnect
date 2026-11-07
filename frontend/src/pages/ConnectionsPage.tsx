import { Link } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import '../styles/connections.css';

export default function ConnectionsPage() {
  return <section className="connections-page" aria-labelledby="connections-title">
    <p className="connections-eyebrow">Tu comunidad</p>
    <h1 id="connections-title">Conexiones</h1>
    <p className="connections-intro">Encontrá nuevas formas de conectar con otros estudiantes.</p>
    <div className="connections-options">
      <Link className="connections-card" to="/conexiones/cambio-comision">
        <span className="connections-icon"><HomeIcon name="people" size={24} /></span>
        <div><h2>Cambio de comisión</h2><p>Buscá un intercambio 1x1 con alguien que necesite el cambio inverso al tuyo.</p><span className="connections-card-action">Explorar intercambios <HomeIcon name="arrow" size={16} /></span></div>
      </Link>
      <Link className="connections-card" to="/conexiones/grupos-de-trabajo">
        <span className="connections-icon"><HomeIcon name="people" size={24} /></span>
        <div><h2>Grupos de trabajo</h2><p>Publicá tu grupo o pedí sumarte a uno de tu comisión.</p>
          <span className="connections-card-action">Explorar grupos <HomeIcon name="arrow" size={16} /></span></div>
      </Link>
    </div>
  </section>;
}
