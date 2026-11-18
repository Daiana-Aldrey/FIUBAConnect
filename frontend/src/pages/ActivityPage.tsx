import PageHeading from '../components/PageHeading';
import { useEffect, useState, useMemo } from 'react';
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

type ActivityFilter = 'all' | 'posts' | 'matches' | 'requests';

const FILTER_LABELS: Record<ActivityFilter, string> = {
  all: 'Toda la actividad',
  posts: 'Publicaciones',
  matches: 'Matches',
  requests: 'Solicitudes'
};

const POST_ACTIONS = new Set([
  'POST_CREATED',
  'COMMENT_CREATED',
  'POST_RATED',
  'FILE_UPLOADED',
  'REVIEW_PUBLISHED',
  'EXCHANGE_REQUEST_SENT'
]);

export default function ActivityPage() {
  const [allItems, setAllItems] = useState<ActivityItemDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [filter, setFilter] = useState<ActivityFilter>('all');
  const size = 10;

  useEffect(() => {
    loadActivity();
  }, []);

  async function loadActivity() {
    setLoading(true);
    try {
      const res = await fetch(`/api/activity?page=0&size=100`, {
        credentials: 'include',
        headers: { Accept: 'application/json' }
      });
      if (!res.ok) throw new Error('No se pudo cargar la actividad');
      const data: ActivityPageResponse = await res.json();
      setAllItems(data.items);
    } catch (e) {
      console.error('Error cargando actividad:', e);
      setAllItems([]);
    } finally {
      setLoading(false);
    }
  }

  const filteredItems = useMemo(() => {
    if (filter === 'all') return allItems;
    return allItems.filter(item => {
      switch (filter) {
        case 'posts':
          return POST_ACTIONS.has(item.actionType);
        case 'matches':
          return item.actionType === 'MATCH_FOUND';
        case 'requests':
          return item.actionType === 'CONNECTION_REQUEST_SENT';
        default:
          return true;
      }
    });
  }, [allItems, filter]);

  const totalPages = Math.ceil(filteredItems.length / size) || 1;
  const currentPageItems = filteredItems.slice(page * size, (page + 1) * size);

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
      <div className="activity-page__filters" style={{ marginBottom: 12, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        {Object.entries(FILTER_LABELS).map(([key, label]) => (
          <button
            key={key}
            type="button"
            className={`btn ${filter === key ? 'btn--primary' : 'btn--secondary'}`}
            onClick={() => {
              setFilter(key as ActivityFilter);
              setPage(0);
            }}
          >
            {label}
          </button>
        ))}
      </div>
      <div className="activity-page__panel">
        {filteredItems.length === 0 ? (
          <div className="home-empty home-empty--compact" style={{ textAlign: 'center', padding: 16 }}>
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={20} />
            </span>
            <h3 style={{ fontSize: '0.9rem', margin: '6px 0 3px 0' }}>Todavía no hay actividad</h3>
            <p style={{ fontSize: '0.8rem', margin: 0 }}>Tus publicaciones, comentarios, solicitudes de conexión y más aparecerán aquí.</p>
          </div>
        ) : (
          <div className="activity-page__list">
            {currentPageItems.map((item) => (
              <ActivityItem key={item.id} item={item} />
            ))}
          </div>
        )}

        {filteredItems.length > 0 && (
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
              Página {page + 1} de {totalPages}
            </span>
            <button
              type="button"
              className="btn btn--secondary"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage(p => p + 1)}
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
