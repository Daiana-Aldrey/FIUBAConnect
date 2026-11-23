import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { connectionsApi, type ConnectionStatusDTO } from '../../api/connections';
import { chatApi } from '../../api/chat';
import ConfirmDialog from '../ConfirmDialog';
import '../../styles/connections.css';

const INVERSE_PENDING_PREFIX = 'INVERSE_PENDING:';

interface ConnectionActionsProps {
  userId: number;
  status: ConnectionStatusDTO;
  onStatusChange: (status: ConnectionStatusDTO) => void;
  /** Se llama después de cualquier acción exitosa (por ejemplo, para refrescar listas). */
  onChanged?: () => void;
  showConnectedLabel?: boolean;
  userName?: string;
}

export function disconnectConfirmation(userName?: string) {
  return {
    title: `¿Desconectarte de ${userName ?? 'esta persona'}?`,
    message: 'El chat quedará en solo lectura y podrás volver a solicitar la conexión más adelante.',
    confirmLabel: 'Desconectar',
  };
}

/**
 * Botones de conexión según el estado con otro usuario:
 * solicitar, cancelar, aceptar/rechazar o enviar mensaje.
 */
export default function ConnectionActions({ userId, status, onStatusChange, onChanged, showConnectedLabel = true, userName }: ConnectionActionsProps) {
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [confirmingDisconnect, setConfirmingDisconnect] = useState(false);

  async function runAction(action: () => Promise<unknown>) {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      await action();
      onStatusChange(await connectionsApi.getConnectionStatus(userId));
      onChanged?.();
    } catch (cause) {
      const message = cause instanceof Error ? cause.message : 'No se pudo actualizar la conexión.';
      if (message.startsWith(INVERSE_PENDING_PREFIX)) {
        // La otra persona ya nos había enviado una solicitud: ofrecer aceptarla.
        onStatusChange({
          status: 'PENDING_RECEIVED',
          requestId: Number(message.slice(INVERSE_PENDING_PREFIX.length)),
          requestStatus: 'PENDING',
          requestCreatedAt: null,
        });
        setError('Esta persona ya te envió una solicitud. Podés aceptarla.');
      } else {
        setError(message);
      }
    } finally {
      setBusy(false);
    }
  }

  async function openChat() {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      const conversation = await chatApi.getOrCreateConversation(userId);
      navigate(`/conexiones/chat/${conversation.id}`);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'No se pudo iniciar el chat.');
      setBusy(false);
    }
  }

  let content = null;
  switch (status.status) {
    case 'NONE':
      content = (
        <button type="button" className="btn btn--primary" disabled={busy}
          onClick={() => runAction(() => connectionsApi.createRequest(userId))}>
          {busy ? 'Enviando…' : 'Solicitar conexión'}
        </button>
      );
      break;
    case 'PENDING_SENT':
      content = status.requestId ? (
        <button type="button" className="btn btn--secondary" disabled={busy}
          onClick={() => runAction(() => connectionsApi.cancelRequest(status.requestId!))}>
          {busy ? 'Cancelando…' : 'Cancelar solicitud'}
        </button>
      ) : <span className="connection-actions__status">Solicitud enviada</span>;
      break;
    case 'PENDING_RECEIVED':
      content = status.requestId ? (
        <div className="connection-actions__buttons">
          <button type="button" className="btn btn--primary" disabled={busy}
            onClick={() => runAction(() => connectionsApi.acceptRequest(status.requestId!))}>
            Aceptar
          </button>
          <button type="button" className="btn btn--secondary" disabled={busy}
            onClick={() => runAction(() => connectionsApi.rejectRequest(status.requestId!))}>
            Rechazar
          </button>
        </div>
      ) : <span className="connection-actions__status">Te envió una solicitud</span>;
      break;
    case 'CONNECTED':
      content = (
        <div className="connection-actions__buttons">
          {showConnectedLabel && (
            <span className="connection-actions__status connection-actions__status--connected">Conectados</span>
          )}
          <button type="button" className="btn btn--primary" disabled={busy} onClick={openChat}>
            Enviar mensaje
          </button>
          <button type="button" className="btn btn--secondary" disabled={busy}
            onClick={() => setConfirmingDisconnect(true)}>
            Desconectar
          </button>
        </div>
      );
      break;
    case 'COOLDOWN':
      content = <span className="connection-actions__status">Podrás volver a solicitar conexión más adelante</span>;
      break;
    case 'BLOCKED':
      content = <span className="connection-actions__status">No se puede solicitar conexión</span>;
      break;
    default:
      content = null;
  }

  return (
    <div className="connection-actions">
      {content}
      {error && <span className="connection-actions__error" role="alert">{error}</span>}
      {confirmingDisconnect && (
        <ConfirmDialog
          {...disconnectConfirmation(userName)}
          onConfirm={() => {
            setConfirmingDisconnect(false);
            runAction(() => connectionsApi.disconnect(userId));
          }}
          onCancel={() => setConfirmingDisconnect(false)}
        />
      )}
    </div>
  );
}
