import PageHeading from '../components/PageHeading';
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
      <header className="connections-page-heading">
        <PageHeading id="connections-title" eyebrow="Tu comunidad" title="Conexiones" description="Buscá estudiantes, gestioná tus solicitudes de conexión y descubrí nuevos matches." />
        <Link className="btn btn--primary connections-messages-link" to="/conexiones/chat">
          <HomeIcon name="message" size={20} />
          Mis mensajes
        </Link>
      </header>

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
