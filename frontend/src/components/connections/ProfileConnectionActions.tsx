import { useEffect, useState } from 'react';
import { connectionsApi, type ConnectionStatusDTO } from '../../api/connections';
import ConnectionActions from './ConnectionActions';

interface ProfileConnectionActionsProps {
  userId: number;
  userName: string;
  onStatusChange: (status: ConnectionStatusDTO) => void;
}

export default function ProfileConnectionActions({ userId, userName, onStatusChange }: ProfileConnectionActionsProps) {
  const [status, setStatus] = useState<ConnectionStatusDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (status) onStatusChange(status);
  }, [status]);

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

  if (loading) return <div className="public-profile-actions" aria-live="polite">Consultando conexión…</div>;
  if (error && !status) return <div className="public-profile-actions public-profile-actions--error" role="alert">{error}</div>;
  if (!status || status.status === 'SELF') return null;

  return (
    <div className="public-profile-actions">
      <ConnectionActions userId={userId} status={status} onStatusChange={setStatus} userName={userName} showConnectedLabel={false} />
    </div>
  );
}
