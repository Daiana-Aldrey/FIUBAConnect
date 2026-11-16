import PageHeading from '../components/PageHeading';
import { useEffect, useState } from 'react';
import { HomeIcon } from '../components/Icons';
import ActivityItem from '../components/activity/ActivityItem';
import '../styles/home.css';
import '../styles/activity-page.css';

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
      <section className="activity-page" aria-label="Mi actividad">
        <p style={{ fontSize: '0.85rem' }}>Cargando actividad…</p>
      </section>
    );
  }

  return (
    <section className="activity-page" aria-labelledby="activity-page-title">
      <header className="activity-page__header">
        <PageHeading id="activity-page-title" eyebrow="Tu recorrido en FIUBA Connect" title="Mi actividad" description="Tus publicaciones, comentarios y conexiones recientes." />
      </header>
      <div className="activity-page__panel">
        {items.length === 0 ? (
          <div className="home-empty home-empty--compact" style={{ textAlign: 'center', padding: 16 }}>
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={20} />
            </span>
            <h3 style={{ fontSize: '0.9rem', margin: '6px 0 3px 0' }}>Todavía no hay actividad</h3>
            <p style={{ fontSize: '0.8rem', margin: 0 }}>Tus publicaciones, comentarios, solicitudes de conexión y más aparecerán aquí.</p>
          </div>
        ) : (
          <div className="activity-page__list">
            {items.map((item) => (
              <ActivityItem key={item.id} item={item} />
            ))}
          </div>
        )}

        {items.length > 0 && (
          <footer className="activity-page__pagination">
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
      </div>
    </section>
  );
}

interface ActivityPageResponse {
  items: ActivityItemDto[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
}
