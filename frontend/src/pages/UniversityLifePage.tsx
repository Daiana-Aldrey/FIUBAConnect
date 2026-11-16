import PageHeading from '../components/PageHeading';
import { Link } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import '../styles/connections.css';

export default function UniversityLifePage() {
  return <section className="connections-page" aria-labelledby="university-title">
    <PageHeading id="university-title" eyebrow="Comunidad FIUBA" title="Vida universitaria" description="Información y experiencias para acompañar tu paso por la facultad." />
    <div className="connections-options">
      <Link className="connections-card" to="/vida-universitaria/reviews">
        <span className="connections-icon"><HomeIcon name="message" size={24} /></span>
        <div><h2>Reviews de cátedras</h2><p>Conocé las valoraciones y experiencias de otros estudiantes antes de elegir dónde cursar.</p><span className="connections-card-action">Consultar reviews <HomeIcon name="arrow" size={16} /></span></div>
      </Link>
      <Link className="connections-card" to="/vida-universitaria/cambio-comision">
        <span className="connections-icon"><HomeIcon name="people" size={24} /></span>
        <div>
          <h2>Cambio de comisión</h2>
          <p>Buscá un intercambio 1x1 con alguien que necesite el cambio inverso al tuyo.</p>
          <span className="connections-card-action">Explorar intercambios <HomeIcon name="arrow" size={16} /></span>
        </div>
      </Link>
      <Link className="connections-card" to="/vida-universitaria/grupos-de-trabajo">
        <span className="connections-icon"><HomeIcon name="people" size={24} /></span>
        <div>
          <h2>Grupos de trabajo</h2>
          <p>Publicá tu grupo o pedí sumarte a uno de tu comisión.</p>
          <span className="connections-card-action">Explorar grupos <HomeIcon name="arrow" size={16} /></span>
        </div>
      </Link>
    </div>
  </section>;
}
