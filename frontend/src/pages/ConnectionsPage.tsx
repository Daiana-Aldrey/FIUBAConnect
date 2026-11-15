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
      <header className="connections-page-heading">
        <h1 id="connections-title">Conexiones</h1>
        <Link className="btn btn--primary connections-messages-link" to="/conexiones/chat">
          <HomeIcon name="message" size={20} />
          Mis mensajes
        </Link>
      </header>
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

    </section>
  );
}
