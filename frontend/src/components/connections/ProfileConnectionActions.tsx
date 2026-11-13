import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { connectionsApi, type ConnectionStatusDTO } from '../../api/connections';
import { chatApi } from '../../api/chat';

interface ProfileConnectionActionsProps {
  userId: number;
}

export default function ProfileConnectionActions({ userId }: ProfileConnectionActionsProps) {
  const navigate = useNavigate();
  const [status, setStatus] = useState<ConnectionStatusDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [actionLoading, setActionLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    connectionsApi.getConnectionStatus(userId)
      .then(value => {
        if (!cancelled) setStatus(value);
      })
      .catch((cause: Error) => {
        if (!cancelled) setError(cause.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => { cancelled = true; };
  }, [userId]);

  async function runAction(action: () => Promise<unknown>) {
    if (actionLoading) return;
    setActionLoading(true);
    setError(null);
    try {
      await action();
      const updated = await connectionsApi.getConnectionStatus(userId);
      setStatus(updated);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'No se pudo actualizar la conexión.');
    } finally {
      setActionLoading(false);
    }
  }

  if (loading) return <div className="public-profile-actions" aria-live="polite">Consultando conexión…</div>;
  if (error && !status) return <div className="public-profile-actions public-profile-actions--error" role="alert">{error}</div>;
  if (!status || status.status === 'SELF') return null;

  const action = status.requestId
    ? status.status === 'PENDING_RECEIVED'
      ? <div className="public-profile-action-buttons">
          <button type="button" className="btn btn--primary" disabled={actionLoading} onClick={() => runAction(() => connectionsApi.acceptRequest(status.requestId!))}>Aceptar conexión</button>
          <button type="button" className="btn btn--secondary" disabled={actionLoading} onClick={() => runAction(() => connectionsApi.rejectRequest(status.requestId!))}>Rechazar</button>
        </div>
      : status.status === 'PENDING_SENT'
        ? <button type="button" className="btn btn--secondary" disabled={actionLoading} onClick={() => runAction(() => connectionsApi.cancelRequest(status.requestId!))}>{actionLoading ? 'Cancelando…' : 'Cancelar solicitud'}</button>
        : null
    : status.status === 'NONE'
      ? <button type="button" className="btn btn--primary" disabled={actionLoading} onClick={() => runAction(() => connectionsApi.createRequest(userId))}>{actionLoading ? 'Enviando…' : 'Solicitar conexión'}</button>
      : null;

  return (
    <div className="public-profile-actions">
      {action}
      {status.status === 'CONNECTED' && (
        <div className="public-profile-action-buttons">
          <span className="public-profile-connection-status" style={{ alignSelf: 'center' }}>Ya están conectados</span>
          <button
            type="button"
            className="btn btn--primary"
            onClick={async () => {
              try {
                const conv = await chatApi.getOrCreateConversation(userId);
                navigate(`/conexiones/chat/${conv.id}`);
              } catch (err: any) {
                setError(err.message || 'No se pudo iniciar el chat');
              }
            }}
          >
            Enviar mensaje
          </button>
        </div>
      )}
      {status.status === 'BLOCKED' && <span className="public-profile-connection-status">No se puede solicitar conexión</span>}
      {status.status === 'COOLDOWN' && <span className="public-profile-connection-status">Podrás volver a solicitar conexión más adelante</span>}
      {error && <span className="public-profile-actions--error" role="alert">{error}</span>}
    </div>
  );
}
