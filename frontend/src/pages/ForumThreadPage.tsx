// src/pages/ForumThreadPage.tsx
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
type ForumDto = { id: number; name: string; subject: Subject; professors: string[] };

function formatDate(iso: string) {
  const d = new Date(iso);
  return new Intl.DateTimeFormat('es-AR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  }).format(d);
}

export default function ForumThreadPage() {
  const { professorshipId } = useParams();
  const [forum, setForum] = useState<ForumDto | null>(null);
  const [loadingForum, setLoadingForum] = useState(true);
  const [errorForum, setErrorForum] = useState<string | null>(null);
  const [postsPage, setPostsPage] = useState<PostsPage | null>(null);
  const [loadingPosts, setLoadingPosts] = useState(false);
  const [errorPosts, setErrorPosts] = useState<string | null>(null);

  const [topicId, setTopicId] = useState<string>('');
  const [type, setType] = useState<string>('');
  const [materialKind, setMaterialKind] = useState<string>('');
  const [page, setPage] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [postsRefresh, setPostsRefresh] = useState(0);
  const size = 20;

  useEffect(() => {
    let cancelled = false;
    setLoadingForum(true);
    fetch('/api/forums/professorships', { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error('Error al cargar foro');
        return res.json();
      })
      .then((data: { mine: ForumDto[]; others: ForumDto[] }) => {
        const all = [...data.mine, ...data.others];
        const found = all.find(f => String(f.id) === String(professorshipId));
        if (!found) throw new Error('Foro no encontrado');
        if (!cancelled) {
          setForum(found);
          setLoadingForum(false);
        }
      })
      .catch(err => {
        if (!cancelled) {
          setErrorForum(err.message);
          setLoadingForum(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [professorshipId]);

  const subjectCode = forum?.subject.code;

  useEffect(() => {
    if (!subjectCode) return;
    let cancelled = false;
    setLoadingPosts(true);
    setErrorPosts(null);
    const params = new URLSearchParams();
    params.set('subject_code', subjectCode);
    params.set('professorship_id', String(professorshipId));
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
        if (!cancelled) setErrorPosts(err.message);
      })
      .finally(() => {
        if (!cancelled) setLoadingPosts(false);
      });
    return () => {
      cancelled = true;
    };
  }, [subjectCode, professorshipId, topicId, type, materialKind, page, postsRefresh]);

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

  if (loadingForum) {
    return (
      <div className="home-page foros-page">
        <section className="home-panel">
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={24} />
            </span>
            <h3>Cargando foro de cátedra…</h3>
            <p>Obteniendo información de la materia y sus publicaciones.</p>
          </div>
        </section>
      </div>
    );
  }

  if (errorForum || !forum) {
    return (
      <div className="home-page foros-page">
        <section className="academic-picker card" role="status">
          <div className="academic-head" style={{ marginBottom: 0, alignItems: 'center' }}>
            <div>
              <p className="eyebrow">FOROS</p>
              <h2>{errorForum || 'Foro no encontrado'}</h2>
              <span>No pudimos encontrar la cátedra solicitada o hubo un problema de conexión.</span>
            </div>
            <div>
              <Link to="/foros" className="button" style={{ textDecoration: 'none' }}>
                Volver a foros
              </Link>
            </div>
          </div>
        </section>
      </div>
    );
  }

  const hasActiveFilters = Boolean(topicId || type || materialKind);

  return (
    <div className="home-page foros-page">
      <section className="page-title compact">
        <div>
          <Link to="/foros" className="foros-breadcrumb">
            ← Volver a todos los foros
          </Link>
          <p className="eyebrow">
            {forum.subject.code} · {forum.subject.name}
          </p>
          <h1>{forum.name}</h1>
          <p>{forum.professors.join(', ') || 'Equipo docente'}</p>
        </div>

        <div className="action-group">
          <Link
            to={`/foros/m/${forum.subject.code}`}
            className="btn btn--secondary"
            style={{ textDecoration: 'none' }}
          >
            Ver toda la materia
          </Link>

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

      {showForm && (
        <section className="home-panel" aria-label="Crear nueva publicación">
          <header className="home-panel__header">
            <div>
              <p className="home-eyebrow">Participá en la cátedra</p>
              <h2>Nueva publicación en {forum.name}</h2>
            </div>
          </header>
          <QuestionForm
            preselectedSubjectCode={forum.subject.code}
            preselectedProfessorshipId={Number(professorshipId)}
            onSuccess={() => {
              setShowForm(false);
              setPage(0);
              setPostsRefresh(refresh => refresh + 1);
            }}
          />
        </section>
      )}

      {/* Panel principal de publicaciones */}
      <section className="home-panel" aria-labelledby="posts-heading">
        <header className="home-panel__header">
          <div>
            <p className="home-eyebrow">Comunidad de la cátedra</p>
            <h2 id="posts-heading">Publicaciones y apuntes</h2>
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

        {/* Barra de filtros con el patrón de InterestsStep */}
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
              aria-label="Filtrar por tipo de publicación"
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
              aria-label="Filtrar por clasificación de material"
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

        {errorPosts && (
          <p className="toast-notification toast-notification--error" role="alert">
            Error al cargar las publicaciones de la cátedra.
          </p>
        )}

        {loadingPosts ? (
          <div className="home-empty home-empty--compact">
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={22} />
            </span>
            <h3>Actualizando publicaciones…</h3>
            <p>Buscando hilos en esta cátedra.</p>
          </div>
        ) : !postsPage || postsPage.items.length === 0 ? (
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--green">
              <HomeIcon name="message" size={24} />
            </span>
            <h3>Todavía no hay publicaciones</h3>
            <p>
              {hasActiveFilters
                ? 'No hay resultados para los filtros seleccionados.'
                : 'Sé la primera persona en hacer una consulta o compartir un apunte en esta cátedra.'}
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