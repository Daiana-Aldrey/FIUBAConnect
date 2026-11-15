import { useEffect, useState } from 'react';
import { HomeIcon } from '../components/Icons';
import ActivityItem from '../components/activity/ActivityItem';
import '../styles/home.css';

interface ActivityItemDto {
  id: number;
  actionType: string;
  targetType: string;
  targetId: number;
  subjectCode: string | null;
  metadata: Record<string, any>;
  createdAt: string;
}

export default function ActivityPage() {
  const [items, setItems] = useState<ActivityItemDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const size = 20;

  useEffect(() => {
    loadActivity();
  }, [page]);

  async function loadActivity() {
    setLoading(true);
    try {
      const res = await fetch(`/api/activity?page=${page}&size=${size}`, {
        credentials: 'include',
        headers: { Accept: 'application/json' }
      });
      if (!res.ok) throw new Error('No se pudo cargar la actividad');
      const data: ActivityPageResponse = await res.json();
      setItems(data.items);
      setTotalPages(data.total_pages);
    } catch (e) {
      console.error('Error cargando actividad:', e);
      setItems([]);
    } finally {
      setLoading(false);
    }
  }

  if (loading) {
    return (
      <main className="personal-page">
        <p style={{ fontSize: '0.85rem' }}>Cargando actividad…</p>
      </main>
    );
  }

  return (
    <main className="personal-page" style={{ padding: 12 }}>
      <section className="home-panel personal-form academic-panel" style={{ padding: 10 }}>
        <div className="home-panel__header" style={{ marginBottom: 10, display: 'flex', alignItems: 'center', gap: 8 }}>
          <div>
            <p className="home-eyebrow" style={{ margin: 0, fontSize: '0.75rem' }}>MI ACTIVIDAD</p>
            <h2 style={{ fontSize: '1rem', margin: '2px 0 0 0' }}>Tu actividad reciente</h2>
          </div>
        </div>

        {items.length === 0 ? (
          <div className="home-empty home-empty--compact" style={{ textAlign: 'center', padding: 16 }}>
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={20} />
            </span>
            <h3 style={{ fontSize: '0.9rem', margin: '6px 0 3px 0' }}>Todavía no hay actividad</h3>
            <p style={{ fontSize: '0.8rem', margin: 0 }}>Tus publicaciones, comentarios, solicitudes de conexión y más aparecerán aquí.</p>
          </div>
        ) : (
          <div className="foros-list" style={{ gap: 4 }}>
            {items.map((item) => (
              <ActivityItem key={item.id} item={item} />
            ))}
          </div>
        )}

        {items.length > 0 && (
          <footer className="foros-pagination" style={{ marginTop: 10, display: 'flex', justifyContent: 'center', gap: 8, fontSize: '0.75rem' }}>
            <button
              type="button"
              className="btn btn--secondary"
              disabled={page === 0}
              onClick={() => setPage(page - 1)}
            >
              Anterior
            </button>
            <span className="foros-pagination__info">
              Página {page + 1} de {totalPages || 1}
            </span>
            <button
              type="button"
              className="btn btn--secondary"
              disabled={items.length < size || page + 1 >= totalPages}
              onClick={() => setPage(page + 1)}
            >
              Siguiente
            </button>
          </footer>
        )}
      </section>
    </main>
  );
}

interface ActivityPageResponse {
  items: ActivityItemDto[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
}
