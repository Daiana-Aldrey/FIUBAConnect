import { Link } from 'react-router-dom';
import HomeIcon, { type HomeIconName } from './HomeIcon';

const sections: { label: string; icon: HomeIconName }[] = [
  { label: 'Planificador', icon: 'calendar' },
  { label: 'Foros', icon: 'message' },
  { label: 'Conexiones', icon: 'people' },
  { label: 'Vida universitaria', icon: 'campus' },
];

export default function HomeSidebar() {
  return (
    <aside className="home-sidebar">
      <Link className="home-brand" to="/home" aria-label="FIUBA Connect, inicio">
        <span className="home-brand__mark" aria-hidden="true">F</span>
        <span className="home-brand__name"><strong>FIUBA</strong><span>Connect</span></span>
      </Link>

      <p className="home-sidebar__label">Espacio académico</p>
      <nav className="home-nav" aria-label="Navegación principal">
        <Link className="home-nav__item home-nav__item--active" to="/home" aria-current="page">
          <HomeIcon name="home" />Inicio
        </Link>
        {sections.map(({ label, icon }) => (
          <button className="home-nav__item" type="button" key={label} disabled
            title="Próximamente" aria-label={`${label} (próximamente)`}>
            <HomeIcon name={icon} />{label}
          </button>
        ))}
      </nav>

      <Link
        className="home-sidebar__account"
        to="/perfil/datos-personales"
        aria-label="Editar mis datos personales"
        style={{ color: 'inherit', textDecoration: 'none' }}
      >
        <span className="home-avatar"><HomeIcon name="user" /></span>
        <div><strong>Mi perfil</strong><span>Tu cuenta FIUBA</span></div>
      </Link>
    </aside>
  );
}
