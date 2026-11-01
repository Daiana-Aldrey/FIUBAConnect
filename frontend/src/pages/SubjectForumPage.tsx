// src/pages/SubjectForumPage.tsx
import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import QuestionForm from '../components/forum/QuestionForm';
import VoteButtons from '../components/forum/VoteButtons';
import HomeIcon from '../components/HomeIcon';
import { ChevronDownIcon } from '../components/Icons';
import '../styles/home.css';
import '../styles/planificador.css';
import '../styles/foros.css';

type Author = { id: number; name: string; avatar_url?: string | null };
type Topic = { id: number; name: string };
type Subject = { code: string; name: string };
type Professorship = { id: number; name: string };
type PostSummary = {
  id: number;
  type: 'QUESTION' | 'MATERIAL';
  title: string;
  excerpt: string;
  author: Author;
  created_at: string;
  subject: Subject;
  professorship: Professorship | null;
  topic: Topic;
  material_kind: string | null;
  comments_count: number;
  likes_count: number;
  dislikes_count: number;
  vote_by_me: 'LIKE' | 'DISLIKE' | null;
};
type PostsPage = {
  items: PostSummary[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
};

function formatDate(iso: string) {
  const d = new Date(iso);
  return new Intl.DateTimeFormat('es-AR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  }).format(d);
}

export default function SubjectForumPage() {
  const { subjectCode } = useParams();
  const [postsPage, setPostsPage] = useState<PostsPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [topicId, setTopicId] = useState<string>('');
  const [type, setType] = useState<string>('');
  const [materialKind, setMaterialKind] = useState<string>('');
  const [page, setPage] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [postsRefresh, setPostsRefresh] = useState(0);
  const size = 20;

  useEffect(() => {
    if (!subjectCode) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    const params = new URLSearchParams();
    params.set('subject_code', subjectCode);
    params.set('page', String(page));
    params.set('size', String(size));
    if (topicId) params.set('topic_id', topicId);
    if (type) params.set('type', type);
    if (materialKind) params.set('material_kind', materialKind);

    fetch(`/api/forums/posts?${params.toString()}`, { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error('Error al cargar publicaciones');
        return res.json();
      })
      .then((json: PostsPage) => {
        if (!cancelled) setPostsPage(json);
      })
      .catch(err => {
        if (!cancelled) setError(err.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [subjectCode, topicId, type, materialKind, page, postsRefresh]);

  const topics = useMemo(() => {
    if (!postsPage) return [];
    const map = new Map<number, string>();
    postsPage.items.forEach(p => {
      if (!map.has(p.topic.id)) map.set(p.topic.id, p.topic.name);
    });
    return Array.from(map.entries())
      .map(([id, name]) => ({ id, name }))
      .sort((a, b) => a.name.localeCompare(b.name));
  }, [postsPage]);

  const materialKinds = useMemo(() => {
    if (!postsPage) return [];
    const set = new Set<string>();
    postsPage.items.forEach(p => {
      if (p.material_kind) set.add(p.material_kind);
    });
    return Array.from(set).sort();
  }, [postsPage]);

  const subjectName = postsPage?.items[0]?.subject.name || `Materia ${subjectCode}`;
  const hasActiveFilters = Boolean(topicId || type || materialKind);

  return (
    <div className="home-page foros-page">
      <section className="page-title compact">
        <div>
          <Link to="/foros" className="foros-breadcrumb">
            ← Volver a todos los foros
          </Link>
          <p className="eyebrow">FORO GENERAL DE MATERIA · {subjectCode}</p>
          <h1>{subjectName}</h1>
          <p>Todas las consultas y materiales compartidos entre las cátedras de la materia.</p>
        </div>

        <div className="action-group">
          <button
            type="button"
            className="button save-plan-btn"
            onClick={() => setShowForm(prev => !prev)}
          >
            <HomeIcon name="plus" size={16} />
            {showForm ? 'Cerrar formulario' : 'Nueva publicación'}
          </button>
        </div>
      </section>

      {showForm && subjectCode && (
        <section className="home-panel" aria-label="Crear nueva publicación en la materia">
          <header className="home-panel__header">
            <div>
              <p className="home-eyebrow">Comunidad de {subjectCode}</p>
              <h2>Publicar en {subjectName}</h2>
            </div>
          </header>
          <QuestionForm
            preselectedSubjectCode={subjectCode}
            onSuccess={() => {
              setShowForm(false);
              setPage(0);
              setPostsRefresh(refresh => refresh + 1);
            }}
          />
        </section>
      )}

      <section className="home-panel" aria-labelledby="subject-posts-heading">
        <header className="home-panel__header">
          <div>
            <p className="home-eyebrow">Actividad transversal</p>
            <h2 id="subject-posts-heading">Publicaciones de la materia</h2>
          </div>
          {hasActiveFilters && (
            <button
              type="button"
              className="home-text-button"
              onClick={() => {
                setTopicId('');
                setType('');
                setMaterialKind('');
                setPage(0);
              }}
            >
              Limpiar filtros
            </button>
          )}
        </header>

        <div className="foros-filters" style={{ marginBottom: 20 }}>
          <div className="foros-select-wrapper">
            <select
              className="foros-select"
              aria-label="Filtrar por tema"
              value={topicId}
              onChange={e => {
                setTopicId(e.target.value);
                setPage(0);
              }}
            >
              <option value="">Todos los temas</option>
              {topics.map(t => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
            <span className="foros-select-icon">
              <ChevronDownIcon />
            </span>
          </div>

          <div className="foros-select-wrapper">
            <select
              className="foros-select"
              aria-label="Filtrar por tipo"
              value={type}
              onChange={e => {
                setType(e.target.value);
                setPage(0);
              }}
            >
              <option value="">Todos los tipos</option>
              <option value="QUESTION">Consultas</option>
              <option value="MATERIAL">Material de estudio</option>
            </select>
            <span className="foros-select-icon">
              <ChevronDownIcon />
            </span>
          </div>

          <div className="foros-select-wrapper">
            <select
              className="foros-select"
              aria-label="Filtrar por clasificación"
              value={materialKind}
              onChange={e => {
                setMaterialKind(e.target.value);
                setPage(0);
              }}
            >
              <option value="">Todas las clasificaciones</option>
              {materialKinds.map(k => (
                <option key={k} value={k}>
                  {k}
                </option>
              ))}
            </select>
            <span className="foros-select-icon">
              <ChevronDownIcon />
            </span>
          </div>
        </div>

        {error && (
          <p className="toast-notification toast-notification--error" role="alert">
            {error}
          </p>
        )}

        {loading ? (
          <div className="home-empty home-empty--compact">
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={22} />
            </span>
            <h3>Cargando publicaciones…</h3>
            <p>Reuniendo la actividad de todas las cátedras de la materia.</p>
          </div>
        ) : !postsPage || postsPage.items.length === 0 ? (
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--warm">
              <HomeIcon name="bookmark" size={24} />
            </span>
            <h3>No hay publicaciones para mostrar</h3>
            <p>
              {hasActiveFilters
                ? 'Probá quitando alguno de los filtros activos.'
                : 'Aún no se registraron consultas ni apuntes en esta materia.'}
            </p>
          </div>
        ) : (
          <>
            <div className="foros-list">
              {postsPage.items.map(p => {
                const isQuestion = p.type === 'QUESTION';
                return (
                  <Link key={p.id} to={`/foros/p/${p.id}`} className="home-academic-card">
                    <span
                      className={`home-icon-tile home-icon-tile--${
                        isQuestion ? 'blue' : 'green'
                      }`}
                    >
                      <HomeIcon name={isQuestion ? 'message' : 'bookmark'} />
                    </span>

                    <span className="home-academic-card__text">
                      <span className="foros-meta" style={{ marginTop: 0, marginBottom: 4 }}>
                        <span
                          className={`foros-badge ${
                            isQuestion ? 'foros-badge--question' : 'foros-badge--material'
                          }`}
                        >
                          {isQuestion
                            ? 'Consulta'
                            : `Material${p.material_kind ? ` · ${p.material_kind}` : ''}`}
                        </span>
                        {p.professorship && (
                          <span className="foros-badge foros-badge--topic">
                            {p.professorship.name}
                          </span>
                        )}
                        <span className="foros-badge foros-badge--topic">{p.topic.name}</span>
                      </span>

                      <strong>{p.title}</strong>
                      {p.excerpt && <span className="foros-excerpt">{p.excerpt}</span>}

                      <span className="foros-meta">
                        <span>Por {p.author.name}</span>
                        <span>·</span>
                        <span>{formatDate(p.created_at)}</span>
                        <span>·</span>
                        <span>
                          {p.comments_count}{' '}
                          {p.comments_count === 1 ? 'comentario' : 'comentarios'}
                        </span>
                      </span>
                    </span>

                    <span className="foros-card-actions">
                      <VoteButtons
                        endpoint={`/api/forums/posts/${p.id}/rating`}
                        likesCount={p.likes_count}
                        dislikesCount={p.dislikes_count}
                        voteByMe={p.vote_by_me}
                        onChange={result => {
                          setPostsPage(current => current ? {
                            ...current,
                            items: current.items.map(item => item.id === p.id ? { ...item, ...result } : item),
                          } : current);
                        }}
                      />
                      <HomeIcon name="chevron" size={14} />
                    </span>
                  </Link>
                );
              })}
            </div>

            <footer className="foros-pagination">
              <span className="foros-pagination__info">
                Página {postsPage.page + 1} de {postsPage.total_pages || 1} (
                {postsPage.total_elements}{' '}
                {postsPage.total_elements === 1 ? 'resultado' : 'resultados'})
              </span>
              <div className="foros-pagination__actions">
                <button
                  type="button"
                  className="btn btn--secondary"
                  disabled={page === 0}
                  onClick={() => setPage(p => Math.max(0, p - 1))}
                >
                  Anterior
                </button>
                <button
                  type="button"
                  className="btn btn--secondary"
                  disabled={page + 1 >= postsPage.total_pages}
                  onClick={() => setPage(p => p + 1)}
                >
                  Siguiente
                </button>
              </div>
            </footer>
          </>
        )}
      </section>
    </div>
  );
}