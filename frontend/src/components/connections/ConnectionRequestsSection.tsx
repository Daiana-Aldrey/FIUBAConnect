import { useEffect, useState } from 'react';
import { HomeIcon } from '../../components/Icons';
import { connectionsApi, type ConnectionRequestDTO, type UserConnectionDTO } from '../../api/connections';
import { chatApi } from '../../api/chat';
import UserAvatar from '../UserAvatar';
import ConfirmDialog from '../ConfirmDialog';
import { disconnectConfirmation } from './ConnectionActions';
import { Link, useNavigate } from 'react-router-dom';
import '../../styles/connections.css';

type Tab = 'received' | 'sent' | 'connections';

interface ConnectionRequestsSectionProps {
  activeTab: Tab;
  onTabChange: (tab: Tab) => void;
  refreshKey: number;
  onRequestChanged: () => void;
}

export default function ConnectionRequestsSection({
  activeTab,
  onTabChange,
  refreshKey,
  onRequestChanged,
}: ConnectionRequestsSectionProps) {
  const [receivedRequests, setReceivedRequests] = useState<ConnectionRequestDTO[]>([]);
  const [sentRequests, setSentRequests] = useState<ConnectionRequestDTO[]>([]);
  const [connections, setConnections] = useState<UserConnectionDTO[]>([]);
  const [loading, setLoading] = useState({ received: true, sent: true, connections: true });
  const [error, setError] = useState<string | null>(null);
  const [actionLoading, setActionLoading] = useState<number | null>(null);
  const [openingChatUserId, setOpeningChatUserId] = useState<number | null>(null);
  const [disconnectingUserId, setDisconnectingUserId] = useState<number | null>(null);
  const [confirmDisconnect, setConfirmDisconnect] = useState<UserConnectionDTO | null>(null);
  const navigate = useNavigate();

  useEffect(() => {
    loadReceived();
    loadSent();
    loadConnections();
  }, [refreshKey]);

  async function loadReceived() {
    setLoading(l => ({ ...l, received: true }));
    try {
      const data = await connectionsApi.getPendingReceivedRequests();
      setReceivedRequests(data);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(l => ({ ...l, received: false }));
    }
  }

  async function loadSent() {
    setLoading(l => ({ ...l, sent: true }));
    try {
      const data = await connectionsApi.getSentRequests();
      setSentRequests(data);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(l => ({ ...l, sent: false }));
    }
  }

  async function loadConnections() {
    setLoading(l => ({ ...l, connections: true }));
    try {
      const data = await connectionsApi.getConnections();
      setConnections(data);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(l => ({ ...l, connections: false }));
    }
  }

  async function handleAccept(requestId: number) {
    setActionLoading(requestId);
    try {
      await connectionsApi.acceptRequest(requestId);
      await loadReceived();
      await loadConnections();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setActionLoading(null);
    }
  }

  async function handleReject(requestId: number) {
    setActionLoading(requestId);
    try {
      await connectionsApi.rejectRequest(requestId);
      await loadReceived();
      await loadSent();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setActionLoading(null);
    }
  }

  /** Obtiene (o crea) la conversación con esa persona y abre su chat puntual. */
  async function handleOpenChat(userId: number) {
    if (openingChatUserId !== null) return;
    setOpeningChatUserId(userId);
    setError(null);
    try {
      const conversation = await chatApi.getOrCreateConversation(userId);
      navigate(`/conexiones/chat/${conversation.id}`);
    } catch (e: any) {
      setError(e.message || 'No se pudo abrir el chat.');
    } finally {
      setOpeningChatUserId(null);
    }
  }

  /** Quita la conexión establecida con esa persona (el chat queda en solo lectura). */
  async function handleDisconnect(userId: number) {
    if (disconnectingUserId !== null) return;
    setDisconnectingUserId(userId);
    setError(null);
    try {
      await connectionsApi.disconnect(userId);
      await loadConnections();
      onRequestChanged();
    } catch (e: any) {
      setError(e.message || 'No se pudo desconectar.');
    } finally {
      setDisconnectingUserId(null);
    }
  }

  async function handleCancel(requestId: number) {
    setActionLoading(requestId);
    try {
      await connectionsApi.cancelRequest(requestId);
      await loadSent();
      onRequestChanged();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setActionLoading(null);
    }
  }

  function formatDate(iso: string) {
    const d = new Date(iso);
    return new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }).format(d);
  }

  function getStatusLabel(status: ConnectionRequestDTO['status']) {
    const labels: Record<string, string> = { PENDING: 'Pendiente', ACCEPTED: 'Aceptada', REJECTED: 'Rechazada', CANCELLED: 'Cancelada' };
    return labels[status] || status;
  }

  const tabs: { id: Tab; label: string; count: number }[] = [
    { id: 'received', label: 'Solicitudes recibidas', count: receivedRequests.length },
    { id: 'sent', label: 'Solicitudes enviadas', count: sentRequests.length },
    { id: 'connections', label: 'Mis conexiones', count: connections.length },
  ];

  return (
    <section className="connections-section" aria-labelledby="connections-section-title">
      <div className="connections-tabs" role="tablist">
        {tabs.map(tab => (
          <button
            key={tab.id}
            role="tab"
            aria-selected={activeTab === tab.id}
            onClick={() => onTabChange(tab.id)}
            className={`connections-tab${activeTab === tab.id ? ' connections-tab--active' : ''}`}
          >
            {tab.label}
            <span className="connections-tab-count">{tab.count}</span>
          </button>
        ))}
      </div>

      {error && <div className="connections-error" role="alert">{error}</div>}

      {activeTab === 'received' && (
        <div className="connections-list" role="tabpanel">
          {loading.received ? (
            <p className="connections-loading">Cargando solicitudes recibidas…</p>
          ) : receivedRequests.length === 0 ? (
            <div className="connections-empty">
              <HomeIcon name="message" size={32} />
              <h3>No hay solicitudes recibidas</h3>
              <p>Cuando alguien te envíe una solicitud, aparecerá aquí.</p>
            </div>
          ) : (
            receivedRequests.map(req => (
              <article key={req.id} className={`connections-card connections-card--received ${req.status.toLowerCase()}`}>
                <div className="connections-card-header">
                  <div className="connections-user">
                    <UserAvatar className="connections-avatar" name={req.fromUserName} avatarUrl={req.fromUserAvatarUrl} fallbackMode="single" />
                    <div className="connections-user-info">
                      <Link to={`/perfil/${req.fromUserId}`} className="connections-user-link">{req.fromUserName}</Link>
                      <span className="connections-meta">Llegó el {formatDate(req.createdAt)}</span>
                    </div>
                  </div>
                  <span className={`connections-status connections-status--${req.status.toLowerCase()}`}>
                    {getStatusLabel(req.status)}
                  </span>
                </div>
                {req.status === 'PENDING' && (
                  <div className="connections-card-actions">
                    <button
                      type="button"
                      className="btn btn--primary"
                      onClick={() => handleAccept(req.id)}
                      disabled={actionLoading === req.id}
                    >
                      {actionLoading === req.id ? 'Aceptando…' : 'Aceptar'}
                    </button>
                    <button
                      type="button"
                      className="btn btn--secondary"
                      onClick={() => handleReject(req.id)}
                      disabled={actionLoading === req.id}
                    >
                      {actionLoading === req.id ? 'Rechazando…' : 'Rechazar'}
                    </button>
                  </div>
                )}
              </article>
            ))
          )}
        </div>
      )}

      {activeTab === 'sent' && (
        <div className="connections-list" role="tabpanel">
          {loading.sent ? (
            <p className="connections-loading">Cargando solicitudes enviadas…</p>
          ) : sentRequests.length === 0 ? (
            <div className="connections-empty">
              <HomeIcon name="arrow" size={32} />
              <h3>No hay solicitudes enviadas</h3>
              <p>Las solicitudes que envíes a otros usuarios aparecerán aquí.</p>
            </div>
          ) : (
            sentRequests.map(req => (
              <article key={req.id} className={`connections-card connections-card--sent ${req.status.toLowerCase()}`}>
                <div className="connections-card-header">
                  <div className="connections-user">
                    <UserAvatar className="connections-avatar" name={req.toUserName} avatarUrl={req.toUserAvatarUrl} fallbackMode="single" />
                    <div className="connections-user-info">
                      <Link to={`/perfil/${req.toUserId}`} className="connections-user-link">{req.toUserName}</Link>
                      <span className="connections-meta">Enviada el {formatDate(req.createdAt)}</span>
                    </div>
                  </div>
                  <span className={`connections-status connections-status--${req.status.toLowerCase()}`}>
                    {getStatusLabel(req.status)}
                  </span>
                </div>
                {req.status === 'PENDING' && (
                  <div className="connections-card-actions">
                    <button
                      type="button"
                      className="btn btn--danger"
                      onClick={() => handleCancel(req.id)}
                      disabled={actionLoading === req.id}
                    >
                      {actionLoading === req.id ? 'Cancelando…' : 'Cancelar solicitud'}
                    </button>
                  </div>
                )}
              </article>
            ))
          )}
        </div>
      )}

      {activeTab === 'connections' && (
        <div className="connections-list" role="tabpanel">
          {loading.connections ? (
            <p className="connections-loading">Cargando conexiones…</p>
          ) : connections.length === 0 ? (
            <div className="connections-empty">
              <HomeIcon name="people" size={32} />
              <h3>No hay conexiones aún</h3>
              <p>Cuando aceptes una solicitud o te acepten una, la conexión aparecerá aquí.</p>
            </div>
          ) : (
            connections.map(conn => (
              <article key={conn.id} className="connections-card connections-card--connection">
                <div className="connections-card-header">
                  <div className="connections-user">
                    <UserAvatar className="connections-avatar" name={conn.userName} avatarUrl={conn.avatarUrl} fallbackMode="single" />
                    <div className="connections-user-info">
                      <Link to={`/perfil/${conn.userId}`} className="connections-user-link">{conn.userName}</Link>
                      <span className="connections-meta">Conectado desde el {new Intl.DateTimeFormat('es-AR', {
                        day: 'numeric', month: 'long', year: 'numeric',
                      }).format(new Date(conn.createdAt))}</span>
                    </div>
                  </div>
                  <span className="connections-status connections-status--connected">Conectados</span>
                </div>
                <div className="connections-card-actions">
                  <button
                    type="button"
                    className="btn btn--primary"
                    style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}
                    disabled={openingChatUserId !== null}
                    onClick={() => handleOpenChat(conn.userId)}
                  >
                    <HomeIcon name="message" size={16} />
                    {openingChatUserId === conn.userId ? 'Abriendo chat…' : 'Abrir chat'}
                  </button>
                  <button
                    type="button"
                    className="btn btn--secondary"
                    disabled={disconnectingUserId !== null}
                    onClick={() => setConfirmDisconnect(conn)}
                  >
                    {disconnectingUserId === conn.userId ? 'Desconectando…' : 'Desconectar'}
                  </button>
                </div>
              </article>
            ))
          )}
        </div>
      )}
      {confirmDisconnect && (
        <ConfirmDialog
          {...disconnectConfirmation(confirmDisconnect.userName)}
          onConfirm={() => {
            setConfirmDisconnect(null);
            handleDisconnect(confirmDisconnect.userId);
          }}
          onCancel={() => setConfirmDisconnect(null)}
        />
      )}
    </section>
  );
}