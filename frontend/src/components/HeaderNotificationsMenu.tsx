import { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import HomeIcon, { type HomeIconName } from './HomeIcon';
import { csrfHeaders } from '../api/csrf';
import '../styles/notifications.css';

interface NotificationItem {
  id: number;
  type: string;
  title: string;
  message: string;
  link: string;
  actor?: { id: number; name: string; avatarUrl?: string | null } | null;
  post?: { id: number; title: string } | null;
  read: boolean;
  created_at: string;
}

function formatRelativeTime(iso: string) {
  try {
    const d = new Date(iso);
    const now = new Date();
    const diffMs = now.getTime() - d.getTime();
    const diffMins = Math.floor(diffMs / 60000);
    const diffHours = Math.floor(diffMs / 3600000);
    const diffDays = Math.floor(diffMs / 86400000);

    if (diffMins < 1) return 'Hace instantes';
    if (diffMins < 60) return `${diffMins}m`;
    if (diffHours < 24) return diffHours === 1 ? '1h' : `${diffHours}hs`;
    if (diffDays === 1) return 'Ayer';
    if (diffDays < 7) return `${diffDays}d`;

    return new Intl.DateTimeFormat('es-AR', {
      day: '2-digit',
      month: 'short',
    }).format(d);
  } catch {
    return iso;
  }
}

function getNotificationBadge(type: string): {
  icon: HomeIconName;
  tileClass: string;
  label: string;
} {
  switch (type) {
    case 'CONNECTION_REQUEST':
      return { icon: 'people', tileClass: 'notification-icon-tile--blue', label: 'Solicitud' };
    case 'CONNECTION_ACCEPTED':
      return { icon: 'sparkle', tileClass: 'notification-icon-tile--green', label: 'Conexión' };
    case 'CONNECTION_REJECTED':
      return { icon: 'people', tileClass: 'notification-icon-tile--rose', label: 'Rechazada' };
    case 'NEW_MESSAGE':
      return { icon: 'message', tileClass: 'notification-icon-tile--blue', label: 'Mensaje' };
    case 'MATCH_FOUND':
      return { icon: 'people', tileClass: 'notification-icon-tile--purple', label: 'Match' };
    case 'MATCH_UPDATED':
      return { icon: 'filter', tileClass: 'notification-icon-tile--warm', label: 'Actualización' };
    case 'CONTENT_COMMENTED':
    case 'POST_COMMENTED':
      return { icon: 'message', tileClass: 'notification-icon-tile--rose', label: 'Comentario' };
    case 'FOLLOWED_CONTENT':
      return { icon: 'book', tileClass: 'notification-icon-tile--teal', label: 'Seguimiento' };
    case 'ACADEMIC_REMINDER':
      return { icon: 'calendar', tileClass: 'notification-icon-tile--warm', label: 'Agenda' };
    case 'MATERIAL':
      return { icon: 'book', tileClass: 'notification-icon-tile--teal', label: 'Material' };
    case 'QUESTION':
      return { icon: 'message', tileClass: 'notification-icon-tile--rose', label: 'Consulta' };
    default:
      return { icon: 'bell', tileClass: 'notification-icon-tile--blue', label: 'Alerta' };
  }
}

export default function HeaderNotificationsMenu() {
  const [isOpen, setIsOpen] = useState(false);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [totalCount, setTotalCount] = useState(0);
  const [unreadCount, setUnreadCount] = useState(0);
  const [loading, setLoading] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();

  const loadUnreadCount = useCallback(() => {
    fetch('/api/notifications/unread-count', { credentials: 'include' })
      .then(res => (res.ok ? res.json() : null))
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

  const loadRecentNotifications = useCallback(() => {
    setLoading(true);
    fetch('/api/notifications?page=0&size=7', { credentials: 'include' })
      .then(res => (res.ok ? res.json() : { items: [], total_elements: 0 }))
      .then(data => {
        setItems(data.items || []);
        setTotalCount(data.total_elements || 0);
      })
      .catch(() => {
        setItems([]);
        setTotalCount(0);
      })
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => {
    loadUnreadCount();
    const handleUpdate = () => {
      loadUnreadCount();
      if (isOpen) {
        loadRecentNotifications();
      }
    };
    window.addEventListener('focus', handleUpdate);
    window.addEventListener('notificationsUpdated', handleUpdate);
    const interval = setInterval(handleUpdate, 10000);
    return () => {
      clearInterval(interval);
      window.removeEventListener('focus', handleUpdate);
      window.removeEventListener('notificationsUpdated', handleUpdate);
    };
  }, [loadUnreadCount, loadRecentNotifications, isOpen]);

  // Carga las notificaciones al abrir el dropdown
  useEffect(() => {
    if (isOpen) {
      loadRecentNotifications();
      loadUnreadCount();
    }
  }, [isOpen, loadRecentNotifications, loadUnreadCount]);

  // Cierra el menú al hacer click afuera o presionar Escape
  useEffect(() => {
    function handleClickOutside(event: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    }
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setIsOpen(false);
      }
    }

    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
      document.addEventListener('keydown', handleKeyDown);
    }
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen]);

  const handleOpenNotification = async (n: NotificationItem) => {
    if (!n.read) {
      try {
        await fetch(`/api/notifications/${n.id}/read`, {
          method: 'PATCH',
          credentials: 'include',
          headers: csrfHeaders(),
        });
        setItems(prev =>
          prev.map(item => (item.id === n.id ? { ...item, read: true } : item))
        );
        setUnreadCount(prev => Math.max(0, prev - 1));
        window.dispatchEvent(new CustomEvent('notificationsUpdated'));
      } catch (e) {
        console.error('Error al marcar notificación como leída', e);
      }
    }

    setIsOpen(false);
    let targetLink = n.link;
    if (n.type === 'ACADEMIC_REMINDER' && (!targetLink || targetLink === '/agenda')) {
      targetLink = '/agenda?view=mine';
    }

    if (targetLink && targetLink.trim() !== '') {
      navigate(targetLink);
    } else if (n.post) {
      navigate(`/foros/p/${n.post.id}`);
    } else {
      navigate('/notificaciones');
    }
  };

  const handleGoToPreferences = () => {
    setIsOpen(false);
    navigate('/notificaciones?config=true');
  };

  const handleViewAll = () => {
    setIsOpen(false);
    navigate('/notificaciones');
  };

  const handleMarkAllRead = async () => {
    try {
      await fetch('/api/notifications/read-all', {
        method: 'PATCH',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      setItems(prev => prev.map(item => ({ ...item, read: true })));
      setUnreadCount(0);
      window.dispatchEvent(new CustomEvent('notificationsUpdated'));
    } catch (e) {
      console.error('Error al marcar todas como leídas', e);
    }
  };

  const handleDeleteNotification = async (e: React.MouseEvent, id: number) => {
    e.stopPropagation();
    try {
      await fetch(`/api/notifications/${id}`, {
        method: 'DELETE',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      setItems(prev => prev.filter(item => item.id !== id));
      window.dispatchEvent(new CustomEvent('notificationsUpdated'));
    } catch (err) {
      console.error('Error al eliminar notificación', err);
    }
  };

  return (
    <div className="header-notifications-wrapper" ref={containerRef}>
      <button
        className={`app-icon-button header-notifications-btn ${isOpen ? 'header-notifications-btn--active' : ''}`}
        type="button"
        aria-label={`Notificaciones ${unreadCount > 0 ? `(${unreadCount} no leídas)` : ''}`}
        aria-expanded={isOpen}
        aria-haspopup="menu"
        onClick={() => setIsOpen(prev => !prev)}
      >
        <HomeIcon name="bell" size={18} />
        {unreadCount > 0 && (
          <span className="header-notifications-badge">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {isOpen && (
        <div className="header-notifications-dropdown" role="menu">
          <div className="header-notifications-dropdown-head">
            <div>
              <strong>Notificaciones</strong>
              {unreadCount > 0 && (
                <span className="header-notifications-count-badge">
                  {unreadCount} nuevas
                </span>
              )}
            </div>
            <div className="header-notifications-head-actions">
              <button
                type="button"
                className="header-notifications-action-btn"
                title="Configurar notificaciones"
                onClick={handleGoToPreferences}
              >
                <HomeIcon name="filter" size={15} />
                <span>Configuración</span>
              </button>
            </div>
          </div>

          <div className="header-notifications-dropdown-list">
            {loading ? (
              <div className="header-notifications-empty">Cargando notificaciones…</div>
            ) : items.length === 0 ? (
              <div className="header-notifications-empty">
                <HomeIcon name="bell" size={24} />
                <p>No tenés notificaciones pendientes</p>
              </div>
            ) : (
              items.map(n => {
                const meta = getNotificationBadge(n.type);
                return (
                  <div
                    key={n.id}
                    className={`header-notification-item ${!n.read ? 'header-notification-item--unread' : ''}`}
                    onClick={() => handleOpenNotification(n)}
                    role="menuitem"
                    tabIndex={0}
                    onKeyDown={e => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        handleOpenNotification(n);
                      }
                    }}
                  >
                    <div className={`header-notification-icon ${meta.tileClass}`}>
                      <HomeIcon name={meta.icon} size={16} />
                    </div>
                    <div className="header-notification-content">
                      <div className="header-notification-meta">
                        <span className="header-notification-tag">{meta.label}</span>
                        <span className="header-notification-time">{formatRelativeTime(n.created_at)}</span>
                        <div className="header-notification-meta-actions">
                          {!n.read && <span className="header-notification-unread-dot" />}
                          <button
                            type="button"
                            className="header-notification-item-delete"
                            title="Eliminar notificación"
                            aria-label="Eliminar notificación"
                            onClick={e => handleDeleteNotification(e, n.id)}
                          >
                            <HomeIcon name="trash" size={13} />
                          </button>
                        </div>
                      </div>
                      <p className="header-notification-title">{n.title}</p>
                      {n.message && <p className="header-notification-desc">{n.message}</p>}
                    </div>
                  </div>
                );
              })
            )}
          </div>

          <div className="header-notifications-dropdown-foot">
            {unreadCount > 0 && (
              <button
                type="button"
                className="header-notifications-mark-read-btn"
                onClick={handleMarkAllRead}
              >
                Marcar leídas
              </button>
            )}
            <button
              type="button"
              className="header-notifications-view-all-btn"
              onClick={handleViewAll}
            >
              <span>{totalCount > 7 ? `Ver todas (${totalCount})` : 'Ver todas las notificaciones'}</span>
              <HomeIcon name="arrow-right" size={12} />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
