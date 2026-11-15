import { useEffect, useRef, useState, useCallback } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { csrfHeaders } from '../api/csrf';
import { HomeIcon, type HomeIconName } from '../components/Icons';
import { useAutoDismiss, SUCCESS_TOAST_DURATION } from '../hooks/useAutoDismiss';
import { useNotifications } from '../features/notifications/NotificationsProvider';
import '../styles/notifications.css';

export interface ActorDto {
  id: number;
  name: string;
  avatarUrl?: string | null;
}

export interface PostRef {
  id: number;
  title: string;
}

export interface NotificationItem {
  id: number;
  type: string;
  title: string;
  message: string;
  link: string;
  actor?: ActorDto | null;
  post?: PostRef | null;
  referenceId?: string | null;
  read: boolean;
  created_at: string;
}

export interface NotificationPreferences {
  connectionRequestsEnabled: boolean;
  connectionAcceptedEnabled: boolean;
  messagesEnabled: boolean;
  matchesEnabled: boolean;
  matchUpdatesEnabled: boolean;
  contentCommentsEnabled: boolean;
  followedContentEnabled: boolean;
  academicRemindersEnabled: boolean;
}

function formatDate(iso: string) {
  try {
    const d = new Date(iso);
    const now = new Date();
    const diffMs = now.getTime() - d.getTime();
    const diffMins = Math.floor(diffMs / 60000);
    const diffHours = Math.floor(diffMs / 3600000);
    const diffDays = Math.floor(diffMs / 86400000);

    if (diffMins < 1) return 'Hace instantes';
    if (diffMins < 60) return `Hace ${diffMins} min`;
    if (diffHours < 24) return diffHours === 1 ? 'Hace 1h' : `Hace ${diffHours}hs`;
    if (diffDays === 1) return 'Ayer';
    if (diffDays < 7) return `Hace ${diffDays} días`;

    return new Intl.DateTimeFormat('es-AR', {
      day: '2-digit',
      month: 'short',
      year: 'numeric',
    }).format(d);
  } catch {
    return iso;
  }
}

function getNotificationMetadata(type: string): {
  icon: HomeIconName;
  tileClass: string;
  tagClass: string;
  tagLabel: string;
} {
  switch (type) {
    case 'CONNECTION_REQUEST':
      return {
        icon: 'people',
        tileClass: 'notification-icon-tile--blue',
        tagClass: 'notification-tag--connection',
        tagLabel: 'Solicitud de conexión',
      };
    case 'CONNECTION_ACCEPTED':
      return {
        icon: 'sparkle',
        tileClass: 'notification-icon-tile--green',
        tagClass: 'notification-tag--accepted',
        tagLabel: 'Conexión aceptada',
      };
    case 'CONNECTION_REJECTED':
      return {
        icon: 'people',
        tileClass: 'notification-icon-tile--rose',
        tagClass: 'notification-tag--rejected',
        tagLabel: 'Solicitud rechazada',
      };
    case 'NEW_MESSAGE':
      return {
        icon: 'message',
        tileClass: 'notification-icon-tile--blue',
        tagClass: 'notification-tag--message',
        tagLabel: 'Nuevo mensaje',
      };
    case 'MATCH_FOUND':
      return {
        icon: 'people',
        tileClass: 'notification-icon-tile--purple',
        tagClass: 'notification-tag--match',
        tagLabel: 'Nuevo match relevante',
      };
    case 'MATCH_UPDATED':
      return {
        icon: 'filter',
        tileClass: 'notification-icon-tile--warm',
        tagClass: 'notification-tag--update',
        tagLabel: 'Actualización de match',
      };
    case 'CONTENT_COMMENTED':
    case 'POST_COMMENTED':
      return {
        icon: 'message',
        tileClass: 'notification-icon-tile--rose',
        tagClass: 'notification-tag--comment',
        tagLabel: 'Comentario en tu contenido',
      };
    case 'FOLLOWED_CONTENT':
      return {
        icon: 'book',
        tileClass: 'notification-icon-tile--teal',
        tagClass: 'notification-tag--follow',
        tagLabel: 'Cátedra/Materia seguida',
      };
    case 'ACADEMIC_REMINDER':
      return {
        icon: 'calendar',
        tileClass: 'notification-icon-tile--warm',
        tagClass: 'notification-tag--agenda',
        tagLabel: 'Recordatorio de agenda',
      };
    case 'MATERIAL':
      return {
        icon: 'book',
        tileClass: 'notification-icon-tile--teal',
        tagClass: 'notification-tag--follow',
        tagLabel: 'Material',
      };
    case 'QUESTION':
      return {
        icon: 'message',
        tileClass: 'notification-icon-tile--rose',
        tagClass: 'notification-tag--comment',
        tagLabel: 'Consulta',
      };
    default:
      return {
        icon: 'bell',
        tileClass: 'notification-icon-tile--blue',
        tagClass: 'notification-tag--connection',
        tagLabel: 'Notificación',
      };
  }
}

export default function NotificationsPage() {
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [filterUnread, setFilterUnread] = useState(false);
  const [searchParams] = useSearchParams();
  const [showPreferences, setShowPreferences] = useState(() => searchParams.get('config') === 'true' || window.location.hash === '#config');
  const [prefs, setPrefs] = useState<NotificationPreferences>({
    connectionRequestsEnabled: true,
    connectionAcceptedEnabled: true,
    messagesEnabled: true,
    matchesEnabled: true,
    matchUpdatesEnabled: true,
    contentCommentsEnabled: true,
    followedContentEnabled: true,
    academicRemindersEnabled: true,
  });
  const [prefsSuccess, setPrefsSuccess] = useAutoDismiss<string | null>(null, SUCCESS_TOAST_DURATION);
  const [prefsError, setPrefsError] = useState<string | null>(null);
  const [showConfirmDeleteAll, setShowConfirmDeleteAll] = useState(false);
  const navigate = useNavigate();
  // Sin polling propio: el contador compartido avisa (con `version`) cuando hay que recargar la lista.
  const { version, publishChange, setUnreadCount } = useNotifications();
  const ownVersion = useRef(-1);

  const loadNotifications = useCallback(() => {
    fetch('/api/notifications', { credentials: 'include' })
      .then(res => (res.ok ? res.json() : { items: [] }))
      .then(data => {
        const notifs: NotificationItem[] = data.items || [];
        setItems(notifs);
        setUnreadCount(notifs.filter(n => !n.read).length);
      })
      .catch(() => setItems([]))
      .finally(() => setLoading(false));
  }, []);

  const loadPreferences = useCallback(() => {
    fetch('/api/notifications/preferences', { credentials: 'include' })
      .then(res => (res.ok ? res.json() : null))
      .then(data => {
        if (data) setPrefs(data);
      })
      .catch(() => {});
  }, []);

  useEffect(() => {
    loadPreferences();
  }, [loadPreferences]);

  // Carga inicial y cada vez que cambian las notificaciones, salvo que el cambio sea de esta página.
  useEffect(() => {
    if (version !== ownVersion.current) loadNotifications();
  }, [version, loadNotifications]);

  useEffect(() => {
    if (searchParams.get('config') === 'true' || window.location.hash === '#config') {
      setShowPreferences(true);
      setTimeout(() => {
        document.getElementById('pref-heading')?.scrollIntoView({ behavior: 'smooth' });
      }, 150);
    }
  }, [searchParams]);

  const notifyChange = (unreadDelta: number | 'all') => {
    setUnreadCount(current => (unreadDelta === 'all' ? 0 : current + unreadDelta));
    ownVersion.current = publishChange();
  };

  const markAllRead = async () => {
    try {
      await fetch('/api/notifications/read-all', {
        method: 'PATCH',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      setItems(prev => prev.map(item => ({ ...item, read: true })));
      notifyChange('all');
    } catch (e) {
      console.error('Error al marcar todas como leídas', e);
    }
  };

  const deleteNotification = async (e: React.MouseEvent, id: number) => {
    e.stopPropagation();
    try {
      await fetch(`/api/notifications/${id}`, {
        method: 'DELETE',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      const wasUnread = items.some(item => item.id === id && !item.read);
      setItems(prev => prev.filter(item => item.id !== id));
      notifyChange(wasUnread ? -1 : 0);
    } catch (e) {
      console.error('Error al eliminar notificación', e);
    }
  };

  const deleteAllNotifications = () => {
    setShowConfirmDeleteAll(true);
  };

  const confirmDeleteAll = async () => {
    setShowConfirmDeleteAll(false);
    try {
      await fetch('/api/notifications', {
        method: 'DELETE',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      setItems([]);
      notifyChange('all');
    } catch (e) {
      console.error('Error al eliminar todas las notificaciones', e);
    }
  };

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
        notifyChange(-1);
      } catch (e) {
        console.error('Error al marcar notificación como leída', e);
      }
    }

    let targetLink = n.link;
    if (n.type === 'ACADEMIC_REMINDER' && (!targetLink || targetLink === '/agenda')) {
      targetLink = '/agenda?view=mine';
    }

    if (targetLink && targetLink.trim() !== '') {
      navigate(targetLink);
    } else if (n.post) {
      navigate(`/foros/p/${n.post.id}`);
    }
  };

  const savePreferences = async () => {
    setPrefsError(null);
    setPrefsSuccess(null);
    try {
      const res = await fetch('/api/notifications/preferences', {
        method: 'PUT',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          ...csrfHeaders(),
        },
        body: JSON.stringify(prefs),
      });
      if (res.ok) {
        const updated = await res.json();
        setPrefs(updated);
        setPrefsSuccess('Preferencias guardadas correctamente.');
      } else {
        setPrefsError('No se pudieron guardar las preferencias.');
      }
    } catch {
      setPrefsError('No se pudieron guardar las preferencias.');
    }
  };

  const unreadCount = items.filter(i => !i.read).length;
  const filteredItems = filterUnread ? items.filter(i => !i.read) : items;

  return (
    <div className="notifications-page">
      <header className="notifications-header">
        <p className="notifications-eyebrow">Centro de alertas e interacciones</p>
        <h1>
          Notificaciones
          {unreadCount > 0 && <span className="notifications-badge">{unreadCount}</span>}
        </h1>
        <p className="notifications-lead">
          Enterate de solicitudes, matches, mensajes, fechas académicas e interacciones
          en tiempo real.
        </p>
      </header>

      <div className="notifications-toolbar">
        <div className="notifications-tabs">
          <button
            type="button"
            className={`notifications-tab-btn ${!filterUnread ? 'notifications-tab-btn--active' : ''}`}
            onClick={() => setFilterUnread(false)}
          >
            Todas ({items.length})
          </button>
          <button
            type="button"
            className={`notifications-tab-btn ${filterUnread ? 'notifications-tab-btn--active' : ''}`}
            onClick={() => setFilterUnread(true)}
          >
            No leídas ({unreadCount})
          </button>
        </div>

        <div className="notifications-actions">
          {unreadCount > 0 && (
            <button
              type="button"
              className="notifications-btn-secondary"
              onClick={markAllRead}
              title="Marcar todas como leídas"
            >
              <HomeIcon name="bookmark" size={16} /> Marcar todas leídas
            </button>
          )}

          {items.length > 0 && (
            <button
              type="button"
              className="notifications-btn-danger"
              onClick={deleteAllNotifications}
              title="Eliminar todas las notificaciones"
            >
              <HomeIcon name="trash" size={16} /> Eliminar todas
            </button>
          )}

          <button
            type="button"
            className={`notifications-btn-secondary ${showPreferences ? 'notifications-tab-btn--active' : ''}`}
            onClick={() => setShowPreferences(p => !p)}
          >
            <HomeIcon name="filter" size={16} /> Configurar alertas
          </button>
        </div>
      </div>

      {/* Panel de configuración de notificaciones opcionales */}
      {showPreferences && (
        <section className="notifications-panel-box" aria-labelledby="pref-heading">
          <h2 id="pref-heading">Configurar qué notificaciones querés recibir</h2>
          <p>
            Podés personalizar qué tipos de eventos opcionales generan alertas en tu cuenta.
          </p>

          <div className="notifications-settings-grid">
            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Solicitudes de conexión</div>
                <div className="notification-setting-sub">Nuevos pedidos para conectar o interactuar</div>
              </div>
              <label className="switch-toggle" aria-label="Solicitudes de conexión">
                <input
                  type="checkbox"
                  checked={prefs.connectionRequestsEnabled}
                  onChange={e =>
                    setPrefs({ ...prefs, connectionRequestsEnabled: e.target.checked })
                  }
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Conexiones aceptadas</div>
                <div className="notification-setting-sub">Confirmaciones de conexión o intercambio</div>
              </div>
              <label className="switch-toggle" aria-label="Conexiones aceptadas">
                <input
                  type="checkbox"
                  checked={prefs.connectionAcceptedEnabled}
                  onChange={e =>
                    setPrefs({ ...prefs, connectionAcceptedEnabled: e.target.checked })
                  }
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Nuevos mensajes</div>
                <div className="notification-setting-sub">Mensajes en tus conversaciones activas</div>
              </div>
              <label className="switch-toggle" aria-label="Nuevos mensajes">
                <input
                  type="checkbox"
                  checked={prefs.messagesEnabled}
                  onChange={e => setPrefs({ ...prefs, messagesEnabled: e.target.checked })}
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Nuevos matches relevantes</div>
                <div className="notification-setting-sub">Coincidencias en cambios de comisión o afinidad</div>
              </div>
              <label className="switch-toggle" aria-label="Matches relevantes">
                <input
                  type="checkbox"
                  checked={prefs.matchesEnabled}
                  onChange={e => setPrefs({ ...prefs, matchesEnabled: e.target.checked })}
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Actualización de match / solicitud</div>
                <div className="notification-setting-sub">Cancelaciones, cambios o rechazos de match</div>
              </div>
              <label className="switch-toggle" aria-label="Actualizaciones de match">
                <input
                  type="checkbox"
                  checked={prefs.matchUpdatesEnabled}
                  onChange={e =>
                    setPrefs({ ...prefs, matchUpdatesEnabled: e.target.checked })
                  }
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Comentarios en contenido propio</div>
                <div className="notification-setting-sub">Respuestas a tus publicaciones en foros</div>
              </div>
              <label className="switch-toggle" aria-label="Comentarios en contenido propio">
                <input
                  type="checkbox"
                  checked={prefs.contentCommentsEnabled}
                  onChange={e =>
                    setPrefs({ ...prefs, contentCommentsEnabled: e.target.checked })
                  }
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Materias / Cátedras seguidas</div>
                <div className="notification-setting-sub">Publicaciones y material en cursos seguidos</div>
              </div>
              <label className="switch-toggle" aria-label="Materias seguidas">
                <input
                  type="checkbox"
                  checked={prefs.followedContentEnabled}
                  onChange={e =>
                    setPrefs({ ...prefs, followedContentEnabled: e.target.checked })
                  }
                />
                <span className="switch-slider" />
              </label>
            </div>

            <div className="notification-setting-card">
              <div>
                <div className="notification-setting-label">Recordatorios de agenda</div>
                <div className="notification-setting-sub">Eventos personales, exámenes y fechas agendadas</div>
              </div>
              <label className="switch-toggle" aria-label="Recordatorios de agenda">
                <input
                  type="checkbox"
                  checked={prefs.academicRemindersEnabled}
                  onChange={e =>
                    setPrefs({ ...prefs, academicRemindersEnabled: e.target.checked })
                  }
                />
                <span className="switch-slider" />
              </label>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
            <button
              type="button"
              className="btn btn--primary"
              style={{ padding: '8px 20px', borderRadius: 8, cursor: 'pointer' }}
              onClick={savePreferences}
            >
              Guardar preferencias
            </button>
            {prefsError && (
              <span className="inline-error-message" role="alert" style={{ width: 'auto' }}>
                {prefsError}
              </span>
            )}
          </div>
        </section>
      )}

      {prefsSuccess && (
        <div className="toast-notification toast-notification--success" role="status">
          {prefsSuccess}
        </div>
      )}

      {/* Lista de Notificaciones */}
      {loading ? (
        <p className="notifications-lead">Cargando notificaciones…</p>
      ) : filteredItems.length === 0 ? (
        <div
          style={{
            textAlign: 'center',
            padding: '48px 16px',
            border: '1px dashed var(--app-border)',
            borderRadius: 12,
            background: 'var(--app-surface)',
          }}
        >
          <span
            style={{
              display: 'inline-grid',
              placeItems: 'center',
              width: 52,
              height: 52,
              borderRadius: '50%',
              background: 'var(--app-soft-green)',
              color: 'var(--color-accent)',
              marginBottom: 12,
            }}
          >
            <HomeIcon name="bell" size={26} />
          </span>
          <h3 style={{ margin: '0 0 6px', fontSize: 17 }}>
            {filterUnread
              ? 'No tenés notificaciones sin leer'
              : 'Aún no tenés notificaciones'}
          </h3>
          <p style={{ margin: 0, color: 'var(--color-muted)', fontSize: 13 }}>
            {filterUnread
              ? '¡Estás al día con todas tus interacciones y eventos!'
              : 'Las alertas de matches, foros, conexiones y agenda aparecerán acá.'}
          </p>
        </div>
      ) : (
        <div className="notifications-list" role="feed" aria-label="Lista de notificaciones">
          {filteredItems.map(n => {
            const meta = getNotificationMetadata(n.type);
            return (
              <article
                key={n.id}
                className={`notification-card ${!n.read ? 'notification-card--unread' : ''}`}
                onClick={() => handleOpenNotification(n)}
                tabIndex={0}
                role="button"
                onKeyDown={e => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    handleOpenNotification(n);
                  }
                }}
                aria-label={`${n.title}: ${n.message || ''}`}
              >
                <div className={`notification-icon-tile ${meta.tileClass}`}>
                  <HomeIcon name={meta.icon} size={22} />
                </div>

                <div className="notification-body">
                  <div className="notification-meta-top">
                    <span className={`notification-tag ${meta.tagClass}`}>
                      {meta.tagLabel}
                    </span>
                    {!n.read && <span className="notification-unread-dot" title="Sin leer" />}
                    <button
                      type="button"
                      className="notification-delete-btn"
                      onClick={e => deleteNotification(e, n.id)}
                      title="Eliminar esta notificación"
                      aria-label="Eliminar notificación"
                    >
                      <HomeIcon name="trash" size={13} />
                      <span>Eliminar</span>
                    </button>
                  </div>

                  <h2 className="notification-title">{n.title}</h2>
                  {n.message && <p className="notification-desc">{n.message}</p>}

                  <div className="notification-footer">
                    {n.actor && (
                      <>
                        <span>Por {n.actor.name}</span>
                        <span>·</span>
                      </>
                    )}
                    <span>{formatDate(n.created_at)}</span>
                    <span>·</span>
                    <span className="notification-card-link">
                      <span>Ver detalle</span>
                      <HomeIcon name="arrow-right" size={12} />
                    </span>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}

      {showConfirmDeleteAll && (
        <div
          className="notifications-modal-backdrop"
          role="presentation"
          onMouseDown={() => setShowConfirmDeleteAll(false)}
        >
          <div
            className="notifications-modal-card"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="delete-all-title"
            onMouseDown={e => e.stopPropagation()}
          >
            <header>
              <div className="notifications-modal-icon-badge">
                <HomeIcon name="trash" size={20} />
              </div>
              <h2 id="delete-all-title">¿Eliminar todas las notificaciones?</h2>
            </header>
            <p>
              Esta acción no se puede deshacer. Se borrarán permanentemente todas las
              notificaciones de tu historial.
            </p>
            <div className="notifications-modal-actions">
              <button
                type="button"
                className="notifications-modal-cancel-btn"
                onClick={() => setShowConfirmDeleteAll(false)}
              >
                Cancelar
              </button>
              <button
                type="button"
                className="notifications-modal-confirm-btn"
                onClick={confirmDeleteAll}
              >
                <HomeIcon name="trash" size={15} />
                Sí, eliminar todas
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
