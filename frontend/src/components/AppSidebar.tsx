import { useEffect, useState, useCallback } from 'react';
import { Link, NavLink, useLocation } from 'react-router-dom';
import { HomeIcon, type HomeIconName } from './Icons';
import { fetchCurrentUser, getCachedCurrentUser } from '../api/auth';
import {
  fetchPersonalProfile,
  getCachedPersonalProfile,
  resolveAvatarUrl,
} from '../api/profile';
import logoMark from '../assets/brand/logo-mark.png';

// Las notificaciones se abren desde la campana del topbar (no se duplican acá).
const sections: { label: string; icon: HomeIconName; to: string }[] = [
  { label: 'Planificador', icon: 'grid', to: '/planificador' },
  { label: 'Foros', icon: 'book', to: '/foros' },
  { label: 'Mensajes', icon: 'message', to: '/conexiones/chat' },
  { label: 'Mi actividad', icon: 'clock', to: '/actividad' },
  { label: 'Mi biblioteca', icon: 'bookmark', to: '/biblioteca' },
  { label: 'Conexiones', icon: 'people', to: '/conexiones' },
  { label: 'Vida universitaria', icon: 'campus', to: '/vida-universitaria' },
];

function readLocalAvatar(): string | null {
  if (localStorage.getItem('user_avatar_type') === 'INITIALS') return null;
  return resolveAvatarUrl(localStorage.getItem('user_avatar'));
}

export default function AppSidebar({ open, onClose }: { open: boolean; onClose: () => void }) {
  const location = useLocation();
  const [avatarUrl, setAvatarUrl] = useState<string | null>(null);
  const [userName, setUserName] = useState<string>('Mi perfil');

  const applyNameFromFallbackAuth = useCallback(async () => {
    try {
      const authData = getCachedCurrentUser() ?? (await fetchCurrentUser());
      if (authData) {
        const nameFromAuth = authData.givenName || authData.name || authData.email;
        if (nameFromAuth) {
          setUserName(nameFromAuth);
        }
      }
    } catch {
      // Ignorar fallo opcional de respaldo de nombre
    }
  }, []);

  const loadProfile = useCallback(() => {
    const localAvatar = readLocalAvatar();
    const avatarType = localStorage.getItem('user_avatar_type');

    fetchPersonalProfile()
      .then((profileData) => {
        // Al cerrar sesión se borra localStorage, así que no queda el avatar de otra cuenta
        const backendAvatar = resolveAvatarUrl(profileData?.avatarUrl);
        const finalAvatar =
          backendAvatar || (avatarType === 'INITIALS' ? null : localAvatar);
        setAvatarUrl(finalAvatar || null);

        if (profileData?.firstName) {
          setUserName(`${profileData.firstName} ${profileData.lastName ?? ''}`.trim());
        } else {
          void applyNameFromFallbackAuth();
        }
      })
      .catch((err) => {
        console.error('Error al cargar perfil en sidebar:', err);
        setAvatarUrl(localAvatar);
      });
  }, [applyNameFromFallbackAuth]);

  useEffect(() => {
    loadProfile();

    const handleAvatarUpdate = (event: Event) => {
      const customEvent = event as CustomEvent<{ avatarUrl?: string | null }>;
      if (customEvent.detail && 'avatarUrl' in customEvent.detail) {
        setAvatarUrl(
          customEvent.detail.avatarUrl ? resolveAvatarUrl(customEvent.detail.avatarUrl) : null
        );
        return;
      }
      setAvatarUrl(readLocalAvatar());
    };

    const handleProfileUpdate = () => {
      const cached = getCachedPersonalProfile();
      if (cached) {
        if (cached.firstName) {
          setUserName(`${cached.firstName} ${cached.lastName ?? ''}`.trim());
        }
        return;
      }
      loadProfile();
    };

    const handleStorageUpdate = () => {
      setAvatarUrl(readLocalAvatar());
    };

    window.addEventListener('avatarUpdated', handleAvatarUpdate);
    window.addEventListener('profileUpdated', handleProfileUpdate);
    window.addEventListener('storage', handleStorageUpdate);

    return () => {
      window.removeEventListener('avatarUpdated', handleAvatarUpdate);
      window.removeEventListener('profileUpdated', handleProfileUpdate);
      window.removeEventListener('storage', handleStorageUpdate);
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
    <aside id="app-sidebar" className={`app-sidebar${open ? ' app-sidebar--open' : ''}`}>
      <div className="app-sidebar__top">
        <Link className="app-brand" to="/home" aria-label="FIUBA Connect, inicio">
          <img className="app-brand__mark" src={logoMark} alt="" aria-hidden="true" />
          <span className="app-brand__name"><strong>FIUBA</strong><span>Connect</span></span>
        </Link>
        <button type="button" className="app-sidebar__close" aria-label="Cerrar menú" onClick={onClose}>
          <HomeIcon name="close" />
        </button>
      </div>

      <p className="app-sidebar__label">Espacio académico</p>
      <nav className="app-nav" aria-label="Navegación principal">
        <NavLink className={({ isActive }) => `app-nav__item${isActive ? ' app-nav__item--active' : ''}`} to="/home" end>
          <HomeIcon name="home" />Inicio
        </NavLink>
        <NavLink className={({ isActive }) => `app-nav__item${isActive ? ' app-nav__item--active' : ''}`} to="/agenda">
          <HomeIcon name="calendar" />Agenda
        </NavLink>
        {sections.map(({ label, icon, to }) => (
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
            <HomeIcon name={icon} />{label}
          </NavLink>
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
