import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';

type NotificationDto = {
  id: number;
  postId: number;
  postTitle: string;
  createdAt: string;
  read: boolean;
};

function csrfHeaders(): HeadersInit {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? { 'X-XSRF-TOKEN': decodeURIComponent(match[1]) } : new Headers();
}

function formatDate(iso: string) {
  const d = new Date(iso);
  return new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: 'short', year: 'numeric' }).format(d);
}

export default function NotificationsPage() {
  const [items, setItems] = useState<NotificationDto[]>([]);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  const load = () => {
    fetch('/api/forums/notifications', { credentials: 'include' })
      .then(res => res.ok ? res.json() : [])
      .then((data: NotificationDto[]) => setItems(data))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    load();
  }, []);

  const open = async (n: NotificationDto) => {
    if (!n.read) {
      try {
        await fetch(`/api/forums/notifications/${n.id}`, {
          method: 'PATCH',
          credentials: 'include',
          headers: csrfHeaders(),
        });
      } catch {}
    }
    navigate(`/foros/p/${n.postId}`);
  };

  if (loading) {
    return (
      <section>
        <p className="eyebrow">Foros</p>
        <h1 className="title">Notificaciones</h1>
        <p className="lead">Cargando…</p>
      </section>
    );
  }

  return (
    <section>
      <p className="eyebrow">Foros</p>
      <h1 className="title">Notificaciones</h1>
      {items.length === 0 && <p className="lead">No hay notificaciones.</p>}
      <div style={{ display: 'grid', gap: 12 }}>
        {items.map(n => (
          <button key={n.id} onClick={() => open(n)} style={{ textAlign: 'left', border: '1px solid var(--app-border)', borderRadius: 8, padding: 12, background: n.read ? 'transparent' : 'var(--app-surface)', cursor: 'pointer' }}>
            <p style={{ margin: 0, fontWeight: 600 }}>{n.postTitle}</p>
            <p style={{ margin: '4px 0 0', fontSize: 12, color: 'var(--color-muted)' }}>{formatDate(n.createdAt)} {n.read ? '' : '· sin leer'}</p>
          </button>
        ))}
      </div>
    </section>
  );
}
