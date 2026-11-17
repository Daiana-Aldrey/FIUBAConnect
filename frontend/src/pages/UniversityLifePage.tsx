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
      <Link className="connections-card" to="/vida-universitaria/mapa">
        <span className="connections-icon">
          <svg
            width={24}
            height={24}
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={1.8}
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="m3 6 6-3 6 3 6-3v15l-6 3-6-3-6 3z" />
            <path d="M9 3v15M15 6v15" />
          </svg>
        </span>
        <div>
          <h2>Mapa de la facultad</h2>
          <p>Explorá los distintos pisos de la sede Paseo Colón.</p>
          <span className="connections-card-action">
            Consultar mapa <HomeIcon name="arrow" size={16} />
          </span>
        </div>
      </Link>
    </div>
  </section>;
}
