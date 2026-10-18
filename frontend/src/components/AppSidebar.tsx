import { Link, NavLink } from 'react-router-dom';
import HomeIcon, { type HomeIconName } from './HomeIcon';

const sections: { label: string; icon: HomeIconName }[] = [
  { label: 'Planificador', icon: 'calendar' },
  { label: 'Foros', icon: 'message' },
  { label: 'Conexiones', icon: 'people' },
  { label: 'Vida universitaria', icon: 'campus' },
];

export default function AppSidebar() {
  return (
    <aside className="app-sidebar">
      <Link className="app-brand" to="/home" aria-label="FIUBA Connect, inicio">
        <span className="app-brand__mark" aria-hidden="true">F</span>
        <span className="app-brand__name"><strong>FIUBA</strong><span>Connect</span></span>
      </Link>

      <p className="app-sidebar__label">Espacio académico</p>
      <nav className="app-nav" aria-label="Navegación principal">
        <NavLink className={({ isActive }) => `app-nav__item${isActive ? ' app-nav__item--active' : ''}`} to="/home" end>
          <HomeIcon name="home" />Inicio
        </NavLink>
        {sections.map(({ label, icon }) => (
          <button className="app-nav__item" type="button" key={label} disabled
            title="Próximamente" aria-label={`${label} (próximamente)`}>
            <HomeIcon name={icon} />{label}
          </button>
        ))}
      </nav>

      <div className="app-sidebar__account">
        <span className="app-avatar"><HomeIcon name="user" /></span>
        <div><strong>Mi perfil</strong><span>Tu cuenta FIUBA</span></div>
      </div>
    </aside>
  );
}
