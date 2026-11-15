import { useState } from 'react';
import { Link } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import ConnectionRequestsSection from '../components/connections/ConnectionRequestsSection';
import SuggestedMatchesSection from '../components/connections/SuggestedMatchesSection';
import UserSearchSection from '../components/connections/UserSearchSection';
import '../styles/connections.css';

type Tab = 'received' | 'sent' | 'connections';

export default function ConnectionsPage() {
  const [activeTab, setActiveTab] = useState<Tab>('received');
  const [connectionsRefreshKey, setConnectionsRefreshKey] = useState(0);

  return (
    <section className="connections-page" aria-labelledby="connections-title">
      <p className="connections-eyebrow">Tu comunidad</p>
      <h1 id="connections-title">Conexiones</h1>
      <p className="connections-intro">Buscá estudiantes, gestioná tus solicitudes de conexión y descubrí nuevos matches.</p>

      <UserSearchSection onRequestChanged={() => setConnectionsRefreshKey(key => key + 1)} />

      <ConnectionRequestsSection
        activeTab={activeTab}
        onTabChange={setActiveTab}
        refreshKey={connectionsRefreshKey}
        onRequestChanged={() => setConnectionsRefreshKey(key => key + 1)}
      />

      <div className="connections-divider">
        <span>O explorá matches sugeridos</span>
      </div>

      <SuggestedMatchesSection
        refreshKey={connectionsRefreshKey}
        onRequestChanged={() => setConnectionsRefreshKey(key => key + 1)}
      />

      <div className="connections-divider">
        <span>Otras formas de conectar</span>
      </div>

      <div className="connections-options">
        <Link className="connections-card" to="/conexiones/chat">
          <span className="connections-icon"><HomeIcon name="message" size={24} /></span>
          <div>
            <h2>Mensajes de conexiones</h2>
            <p>Comunicate con tus conexiones activas para coordinar materias, grupos o permutas.</p>
            <span className="connections-card-action">Abrir chat <HomeIcon name="arrow" size={16} /></span>
          </div>
        </Link>
        <Link className="connections-card" to="/conexiones/cambio-comision">
          <span className="connections-icon"><HomeIcon name="people" size={24} /></span>
          <div>
            <h2>Cambio de comisión</h2>
            <p>Buscá un intercambio 1x1 con alguien que necesite el cambio inverso al tuyo.</p>
            <span className="connections-card-action">Explorar intercambios <HomeIcon name="arrow" size={16} /></span>
          </div>
        </Link>
        <Link className="connections-card" to="/conexiones/grupos-de-trabajo">
          <span className="connections-icon"><HomeIcon name="people" size={24} /></span>
          <div>
            <h2>Grupos de trabajo</h2>
            <p>Publicá tu grupo o pedí sumarte a uno de tu comisión.</p>
            <span className="connections-card-action">Explorar grupos <HomeIcon name="arrow" size={16} /></span>
          </div>
        </Link>
      </div>
    </section>
  );
}
