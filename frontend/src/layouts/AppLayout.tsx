import { useEffect, useState } from 'react';
import { Link, Outlet, useLocation } from 'react-router-dom';
import AppSidebar from '../components/AppSidebar';
import LogoutButton from '../components/LogoutButton';
import HeaderNotificationsMenu from '../components/HeaderNotificationsMenu';
import { HomeIcon } from '../components/Icons';
import AssistantWidget from '../components/assistant/AssistantWidget';
import { NotificationsProvider } from '../features/notifications/NotificationsProvider';
import '../styles/app-layout.css';

/** Marco de las pantallas internas. Login y registro conservan OnboardingLayout. */
export default function AppLayout({ title = 'Inicio' }: { title?: string }) {
  const { pathname } = useLocation();
  const [navOpen, setNavOpen] = useState(false);

  useEffect(() => setNavOpen(false), [pathname]);

  useEffect(() => {
    if (!navOpen) return;
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setNavOpen(false);
    };
    window.addEventListener('keydown', closeOnEscape);
    return () => window.removeEventListener('keydown', closeOnEscape);
  }, [navOpen]);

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
        <AppSidebar open={navOpen} onClose={() => setNavOpen(false)} />
        {navOpen && <button type="button" className="app-nav-backdrop" aria-label="Cerrar menú" onClick={() => setNavOpen(false)} />}
        <div className="app-workspace">
          <header className="app-topbar">
            <button
              type="button"
              className="app-menu-toggle"
              aria-label="Abrir menú de navegación"
              aria-controls="app-sidebar"
              aria-expanded={navOpen}
              onClick={() => setNavOpen(true)}
            >
              <HomeIcon name="menu" size={18} />
              <span className="app-menu-toggle__label">Menú</span>
            </button>
            <nav className="app-breadcrumb" aria-label="Ubicación">
              <span className="app-breadcrumb__root">FIUBA Connect</span><span className="app-breadcrumb__root" aria-hidden="true">/</span><strong>{pageTitle}</strong>
            </nav>
            <div className="app-topbar__actions">
              <Link to="/agenda" className="app-today" aria-label="Ver la agenda de hoy">
                {new Intl.DateTimeFormat('es-AR', { weekday: 'short', day: 'numeric', month: 'short' })
                  .format(new Date()).replace(/[.,]/g, '')}
              </Link>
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
