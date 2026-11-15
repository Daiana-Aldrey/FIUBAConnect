import { useEffect, useState, useCallback } from 'react';
import { Link, NavLink, useLocation } from 'react-router-dom';
import HomeIcon, { type HomeIconName } from './HomeIcon';
import { resolveAvatarUrl } from '../api/profile';

const sections: { label: string; icon: HomeIconName; to?: string }[] = [
  { label: 'Planificador', icon: 'grid', to: '/planificador' },
  { label: 'Foros', icon: 'book', to: '/foros' },
  { label: 'Mensajes', icon: 'message', to: '/conexiones/chat' },
  { label: 'Notificaciones', icon: 'bell', to: '/notificaciones' },
  { label: 'Mi actividad', icon: 'clock', to: '/actividad' },
  { label: 'Mi biblioteca', icon: 'bookmark', to: '/biblioteca' },
  { label: 'Conexiones', icon: 'people', to: '/conexiones' },
  { label: 'Vida universitaria', icon: 'campus', to: '/vida-universitaria' },
];

interface ProfileData {
  firstName?: string;
  lastName?: string;
  avatarUrl?: string;
}

export default function AppSidebar() {
  const location = useLocation();
  const [avatarUrl, setAvatarUrl] = useState<string | null>(null);
  const [userName, setUserName] = useState<string>('Mi perfil');
  const [unreadCount, setUnreadCount] = useState<number>(0);

  const loadUnread = useCallback(() => {
    fetch('/api/notifications/unread-count', { credentials: 'include' })
      .then(res => res.ok ? res.json() : null)
      .then(data => {
        if (data && typeof data.count === 'number') {
          setUnreadCount(data.count);
        } else if (typeof data === 'number') {
          setUnreadCount(data);
        } else {
          setUnreadCount(0);
        }
      })
      .catch(() => setUnreadCount(0));
  }, []);

  useEffect(() => {
    loadUnread();
    const handleUpdate = () => loadUnread();
    window.addEventListener('focus', handleUpdate);
    window.addEventListener('notificationsUpdated', handleUpdate);
    return () => {
      window.removeEventListener('focus', handleUpdate);
      window.removeEventListener('notificationsUpdated', handleUpdate);
    };
  }, [loadUnread]);

  const loadProfile = useCallback(() => {
    const localAvatar = localStorage.getItem('user_avatar');
    const avatarType = localStorage.getItem('user_avatar_type');

    fetch('/api/users/me')
      .then((res) => (res.ok ? res.json() : null))
      .then((profileData: ProfileData | null) => {
        // Al cerrar sesión se borra localStorage, así que no queda el avatar de otra cuenta
        const finalAvatar =
          avatarType === 'INITIALS'
            ? null
            : resolveAvatarUrl(profileData?.avatarUrl) || localAvatar;
        setAvatarUrl(finalAvatar || null);

        if (profileData?.firstName) {
          setUserName(`${profileData.firstName} ${profileData.lastName ?? ''}`.trim());
        } else {
          fetch('/api/auth/me')
            .then((res) => (res.ok ? res.json() : null))
            .then((authData) => {
              if (authData) {
                const nameFromAuth = authData.givenName || authData.name || authData.email;
                if (nameFromAuth) {
                  setUserName(nameFromAuth);
                }
              }
            })
            .catch(() => {});
        }
      })
      .catch((err) => {
        console.error('Error al cargar perfil en sidebar:', err);
        if (avatarType !== 'INITIALS' && localAvatar) {
          setAvatarUrl(resolveAvatarUrl(localAvatar));
        }
      });
  }, []);

  useEffect(() => {
    loadProfile();

    const handleUpdate = () => loadProfile();

    window.addEventListener('avatarUpdated', handleUpdate);
    window.addEventListener('profileUpdated', handleUpdate);
    window.addEventListener('storage', handleUpdate);

    return () => {
      window.removeEventListener('avatarUpdated', handleUpdate);
      window.removeEventListener('profileUpdated', handleUpdate);
      window.removeEventListener('storage', handleUpdate);
    };
  }, [loadProfile]);

  // Función para obtener las iniciales del nombre del usuario
  const initials = (() => {
    if (!userName || userName === 'Mi perfil') return '';
    const parts = userName.trim().split(/\s+/);
    if (parts.length >= 2) {
      return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
    }
    return parts[0] ? parts[0][0].toUpperCase() : '';
  })();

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
        <NavLink className={({ isActive }) => `app-nav__item${isActive ? ' app-nav__item--active' : ''}`} to="/agenda">
          <HomeIcon name="calendar" />Agenda
        </NavLink>
        {sections.map(({ label, icon, to }) => to ? (
          <NavLink
            key={label}
            to={to}
            className={({ isActive }) => {
              let active = isActive;
              if (label === 'Conexiones') {
                if (
                  location.pathname.startsWith('/conexiones/chat') ||
                  location.pathname.startsWith('/mensajes') ||
                  location.pathname.startsWith('/chat')
                ) {
                  active = false;
                }
              } else if (label === 'Mensajes') {
                if (
                  location.pathname.startsWith('/conexiones/chat') ||
                  location.pathname.startsWith('/mensajes') ||
                  location.pathname.startsWith('/chat')
                ) {
                  active = true;
                }
              }
              return `app-nav__item${active ? ' app-nav__item--active' : ''}`;
            }}
          >
            <HomeIcon name={icon} />{label}{label === 'Notificaciones' && unreadCount > 0 && <span style={{ marginLeft: 8, background: 'var(--color-accent)', color: 'white', borderRadius: 999, padding: '0 6px', fontSize: 11, lineHeight: '18px' }}>{unreadCount}</span>}
          </NavLink>
        ) : (
          <button className="app-nav__item" type="button" key={label} disabled
            title="Próximamente" aria-label={`${label} (próximamente)`}>
            <HomeIcon name={icon} />{label}
          </button>
        ))}
      </nav>

      <Link className="app-sidebar__account" to="/perfil/datos-personales" style={{ textDecoration: "none", color: "inherit" }}>
        <span
          className="app-avatar"
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            fontWeight: 700,
            fontSize: '14px',
            textTransform: 'uppercase',
            userSelect: 'none',
          }}
        >
          {avatarUrl ? (
            <img
              src={avatarUrl}
              alt="Avatar de usuario"
              style={{
                width: '100%',
                height: '100%',
                borderRadius: '50%',
                objectFit: 'cover',
              }}
              onError={() => setAvatarUrl(null)}
            />
          ) : initials ? (
            initials
          ) : (
            <HomeIcon name="user" />
          )}
        </span>
        <div>
          <strong>{userName}</strong>
          <span>Tu cuenta FIUBA</span>
        </div>
      </Link>
    </aside>
  );
}
