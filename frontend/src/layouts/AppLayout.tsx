import { Outlet, useLocation } from 'react-router-dom';
import AppSidebar from '../components/AppSidebar';
import HomeIcon from '../components/HomeIcon';
import LogoutButton from '../components/LogoutButton';
import '../styles/app-layout.css';

/** Marco de las pantallas internas. Login y registro conservan OnboardingLayout. */
export default function AppLayout({ title = 'Inicio' }: { title?: string }) {
  const { pathname } = useLocation();
  const pageTitle = pathname === '/vida-universitaria/reviews' ? 'Reviews de cátedras'
    : pathname === '/vida-universitaria' ? 'Vida universitaria'
    : pathname === '/conexiones/grupos-de-trabajo' ? 'Grupos de trabajo'
    : pathname === '/conexiones/cambio-comision' ? 'Cambio de comisión'
    : pathname === '/conexiones' ? 'Conexiones'
    : pathname === '/planificador' ? 'Planificador'
    : pathname === '/agenda' ? 'Agenda'
    : pathname === '/foros' ? 'Foros'
    : title;

  return (
    <div className="app-shell">
      <a className="app-skip-link" href="#app-content">Ir al contenido</a>
      <AppSidebar />
      <div className="app-workspace">
        <header className="app-topbar">
          <nav className="app-breadcrumb" aria-label="Ubicación">
            <span>FIUBA Connect</span><span aria-hidden="true">/</span><strong>{pageTitle}</strong>
          </nav>
          <div className="app-topbar__actions">
            <button className="app-search" type="button" disabled aria-label="Buscar (próximamente)" title="Próximamente">
              <HomeIcon name="search" size={16} /><span>Buscar</span><small>Pronto</small>
            </button>
            <span className="app-year">{new Date().getFullYear()}</span>
            <button className="app-icon-button" type="button" disabled aria-label="Notificaciones (próximamente)" title="Próximamente">
              <HomeIcon name="bell" />
            </button>
            <LogoutButton className="app-logout" />
          </div>
        </header>
        <main id="app-content" className="app-content" tabIndex={-1}>
          <Outlet />
        </main>
      </div>
      <button className="app-assistant" type="button" disabled aria-label="Asistente (próximamente)" title="Próximamente">
        <HomeIcon name="sparkle" size={23} />
      </button>
    </div>
  );
}
