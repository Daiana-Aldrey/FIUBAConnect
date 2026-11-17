import { Outlet, useLocation } from 'react-router-dom';
import AppSidebar from '../components/AppSidebar';
import LogoutButton from '../components/LogoutButton';
import HeaderNotificationsMenu from '../components/HeaderNotificationsMenu';
import AssistantWidget from '../components/assistant/AssistantWidget';
import { NotificationsProvider } from '../features/notifications/NotificationsProvider';
import '../styles/app-layout.css';

/** Marco de las pantallas internas. Login y registro conservan OnboardingLayout. */
export default function AppLayout({ title = 'Inicio' }: { title?: string }) {
  const { pathname } = useLocation();
  const pageTitle = pathname === '/vida-universitaria/mapa' ? 'Mapa de la facultad'
    : pathname === '/vida-universitaria/reviews' ? 'Reviews de cátedras'
    : pathname === '/vida-universitaria' ? 'Vida universitaria'
    : pathname === '/vida-universitaria/grupos-de-trabajo' ? 'Grupos de trabajo'
    : pathname === '/vida-universitaria/cambio-comision' ? 'Cambio de comisión'
    : pathname === '/conexiones' ? 'Conexiones'
    : pathname === '/planificador' ? 'Planificador'
    : pathname === '/agenda' ? 'Agenda'
    : pathname.startsWith('/foros') ? 'Foros'
    : pathname === '/actividad' ? 'Mi actividad'
    : pathname === '/biblioteca' ? 'Mi biblioteca'
    : pathname.startsWith('/notificaciones') ? 'Notificaciones'
    : pathname.startsWith('/perfil') ? 'Perfil'
    : pathname.startsWith('/conexiones/chat') ? 'Mensajes'
    : pathname === '/situacion-academica' ? 'Situación académica'
    : title;

  return (
    <NotificationsProvider>
      <div className="app-shell">
        <a className="app-skip-link" href="#app-content">Ir al contenido</a>
        <AppSidebar />
        <div className="app-workspace">
          <header className="app-topbar">
            <nav className="app-breadcrumb" aria-label="Ubicación">
              <span>FIUBA Connect</span><span aria-hidden="true">/</span><strong>{pageTitle}</strong>
            </nav>
            <div className="app-topbar__actions">
              <span className="app-year">{new Date().getFullYear()}</span>
              <HeaderNotificationsMenu />
              <LogoutButton className="app-logout" />
            </div>
          </header>
          <main id="app-content" className="app-content" tabIndex={-1}>
            <Outlet />
          </main>
        </div>
        <AssistantWidget />
      </div>
    </NotificationsProvider>
  );
}
