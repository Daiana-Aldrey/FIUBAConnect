// src/pages/SubjectForumPage.tsx
import { useEffect, useState } from 'react';
import { csrfHeaders } from '../api/csrf';
import ForumSearchInput from '../components/forum/ForumSearchInput';
import ForumSearchResults, { type Sort } from '../components/forum/ForumSearchResults';
import ForumTopicTags from '../components/forum/ForumTopicTags';
import { Link, useParams } from 'react-router-dom';
import QuestionForm from '../components/forum/QuestionForm';
import RatingButtons from '../components/forum/RatingButtons';
import HomeIcon from '../components/HomeIcon';
import { ChevronDownIcon } from '../components/Icons';
import { CATEGORY_CLASS, type ForumCategory } from '../components/forum/forumCategory';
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
  outdated: boolean;
  comments_count: number;
  likes_count: number;
  dislikes_count: number;
  vote_by_me: 'LIKE' | 'DISLIKE' | null;
};
type ProfessorshipForum = { id: number; name: string; professors: string[]; posts_count: number };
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

  const [query, setQuery] = useState('');
  const [topicId, setTopicId] = useState<string>('');
  const [type, setType] = useState<string>('');
  const [sort, setSort] = useState<Sort>('RELEVANCE');
  const [page, setPage] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [postsRefresh, setPostsRefresh] = useState(0);
  const size = 20;
  const [forum, setForum] = useState<{ code: string; name: string; category: ForumCategory; academic_state?: string | null } | null>(null);
  const [professorships, setProfessorships] = useState<ProfessorshipForum[] | null>(null);
  const [isFollowing, setIsFollowing] = useState(false);

  useEffect(() => {
    if (!subjectCode) return;
    let cancelled = false;
    const code = encodeURIComponent(subjectCode);
    fetch(`/api/forums/subject-forums/${code}`, { credentials: 'include' })
      .then(res => (res.ok ? res.json() : null))
      .then(json => {
        if (!cancelled) setForum(json);
      })
      .catch(() => undefined);
    fetch(`/api/forums/subjects/${code}/professorships`, { credentials: 'include' })
      .then(res => (res.ok ? res.json() : []))
      .then(json => {
        if (!cancelled) setProfessorships(json);
      })
      .catch(() => undefined);
    fetch(`/api/notifications/follows/subjects/${code}`, { credentials: 'include' })
      .then(res => (res.ok ? res.json() : { following: false }))
      .then(data => {
        if (!cancelled) setIsFollowing(Boolean(data.following));
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [subjectCode]);

  const toggleFollowSubject = async () => {
    if (!subjectCode) return;
    const next = !isFollowing;
    setIsFollowing(next);
    try {
      await fetch(`/api/notifications/follows/subjects/${encodeURIComponent(subjectCode)}`, {
        method: next ? 'POST' : 'DELETE',
        credentials: 'include',
        headers: csrfHeaders(),
      });
    } catch {
      setIsFollowing(!next);
    }
  };

  useEffect(() => {
    if (!subjectCode || query) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    const params = new URLSearchParams();
    params.set('subject_code', subjectCode);
    params.set('page', String(page));
    params.set('size', String(size));
    params.set('sort', sort);
    if (topicId) params.set('topic_id', topicId);
    if (type) params.set('type', type);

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
  }, [subjectCode, query, topicId, type, sort, page, postsRefresh]);


  const subjectName = forum?.name || postsPage?.items[0]?.subject.name || `Materia ${subjectCode}`;
  const hasActiveFilters = Boolean(query || topicId || type);

  return (
    <div className="home-page foros-page">
      <section className="page-title compact">
        <div>
          <Link to="/foros" className="btn btn--secondary" style={{ marginBottom: 12, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <HomeIcon name="arrow-left" size={14} /> Volver a todos los foros
          </Link>
          <p className="eyebrow">FORO GENERAL · {subjectCode}</p>
          <h1>{subjectName}</h1>
          <p>Todas las consultas y materiales compartidos entre las cátedras de la materia.</p>
        </div>

        <div className="action-group" style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
          <button
            type="button"
            className={`button ${isFollowing ? 'button-secondary' : 'save-plan-btn'} foros-follow-btn`}
            onClick={toggleFollowSubject}
            title={isFollowing ? 'Dejar de seguir materia' : 'Recibir notificaciones de esta materia'}
          >
            <HomeIcon name={isFollowing ? "bookmark" : "plus"} size={16} />
            {isFollowing ? 'Siguiendo materia' : 'Seguir materia'}
          </button>
          <button
            type="button"
            className="button save-plan-btn foros-new-post-btn"
            onClick={() => setShowForm(prev => !prev)}
          >
            <HomeIcon name="plus" size={16} />
            {showForm ? 'Cerrar formulario' : 'Nueva publicación'}
          </button>
        </div>
      </section>

      {forum?.academic_state === 'IN_PROGRESS' && !isFollowing && (
        <div className="foros-in-progress-callout" role="status">
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <span className="home-icon-tile home-icon-tile--blue" style={{ width: 32, height: 32, flexShrink: 0 }}>
              <HomeIcon name="bell" size={16} />
            </span>
            <p>
              <strong>Estás cursando esta materia.</strong> Seguila para enterarte de nuevas consultas y materiales importantes.
            </p>
          </div>
          <button
            type="button"
            className="foros-btn-sm"
            onClick={toggleFollowSubject}
          >
            <HomeIcon name="plus" size={14} /> Seguir materia
          </button>
        </div>
      )}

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
            availableProfessorships={professorships ?? undefined}
            onSuccess={() => {
              setShowForm(false);
              setPage(0);
              setPostsRefresh(refresh => refresh + 1);
            }}
          />
        </section>
      )}

      <section className="home-academic" aria-labelledby="subforums-heading">
        <div className="home-section-heading">
          <div>
            <p className="home-eyebrow">Subforos</p>
            <h2 id="subforums-heading">Cátedras de la materia</h2>
          </div>
          <p className="home-section-hint">Entrá al foro de una cátedra para ver solo su contenido.</p>
        </div>
        {professorships === null ? null : professorships.length === 0 ? (
          <div className="home-panel">
            <div className="home-empty home-empty--compact">
              <span className="home-icon-tile home-icon-tile--blue"><HomeIcon name="grid" size={22} /></span>
              <h3>Todavía no hay cátedras cargadas</h3>
              <p>Mientras tanto podés usar el foro general de la materia.</p>
            </div>
          </div>
        ) : (
          <div className="foros-grid">
            {professorships.map(p => (
              <Link
                key={p.id}
                to={`/foros/c/${p.id}`}
                className={`home-academic-card foros-subforum-card ${CATEGORY_CLASS[forum?.category ?? 'OTRA']}`}
              >
                <span className="home-icon-tile foros-cat-tile"><HomeIcon name="people" /></span>
                <span className="home-academic-card__text">
                  <strong>{p.name}</strong>
                  <span>{p.professors.length > 0 ? p.professors.join(', ') : 'Docentes a confirmar'}</span>
                  <span className="foros-meta">
                    <span className="foros-badge foros-badge--topic">
                      {p.posts_count} {p.posts_count === 1 ? 'publicación' : 'publicaciones'}
                    </span>
                  </span>
                </span>
                <HomeIcon name="chevron" size={14} />
              </Link>
            ))}
          </div>
        )}
      </section>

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
                setQuery('');
                setTopicId('');
                setType('');
                setPage(0);
              }}
            >
              Limpiar filtros
            </button>
          )}
        </header>

        <div className="foros-forum-tools">
          <ForumSearchInput
            value={query}
            onSearch={value => {
              setQuery(value);
              setPage(0);
              if (!value) setType(current => current === 'ANSWER' ? '' : current);
            }}
            placeholder="Buscar consultas, respuestas y materiales en este foro…"
          />
          <ForumTopicTags
            subjectCode={subjectCode ?? ''}
            value={topicId}
            onChange={id => {
              setTopicId(id);
              setPage(0);
            }}
          />
        </div>

        <div className="foros-filters" style={{ marginBottom: 20 }}>
          <div className="foros-select-wrapper">
            <select
              className="foros-select"
              aria-label="Ordenar publicaciones"
              value={sort}
              onChange={e => {
                setSort(e.target.value as Sort);
                setPage(0);
              }}
            >
              <option value="RELEVANCE">Relevancia</option>
              <option value="NEWEST">Más recientes</option>
              <option value="RATING">Mejor valorados</option>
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
              <option value="">Todo</option>
              <option value="QUESTION">Consultas</option>
              {query && <option value="ANSWER">Respuestas</option>}
              <option value="MATERIAL">Material de estudio</option>
            </select>
            <span className="foros-select-icon">
              <ChevronDownIcon />
            </span>
          </div>
        </div>

        <div className="foros-status-slot" aria-live="polite">
          {error && <p className="inline-error-message" role="alert">{error}</p>}
        </div>

        {query ? (
          <ForumSearchResults
            query={query}
            subjectCode={subjectCode ?? ''}
            topicId={topicId}
            type={type}
            sort={sort}
          />
        ) : loading ? (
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
                        {p.topic && (
                          <span className="foros-badge foros-badge--topic">{p.topic.name}</span>
                        )}
                        {p.outdated && (
                          <span className="foros-badge">Contenido desactualizado</span>
                        )}
                      </span>

                      <strong>{p.title}</strong>
                      {p.excerpt && <span className="foros-excerpt">{p.excerpt}</span>}

                      <span className="foros-meta">
                        <span>Por <span className="foros-author-link">{p.author.name}</span></span>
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
                      <RatingButtons
                        contentType={p.type === 'MATERIAL' ? 'POST_MATERIAL' : 'POST_QUESTION'}
                        contentId={p.id}
                        initialSummary={{
                          likes: p.likes_count,
                          dislikes: p.dislikes_count,
                          total: p.likes_count + p.dislikes_count,
                          noRatings: p.likes_count + p.dislikes_count === 0,
                        }}
                        initialVoteByMe={p.vote_by_me}
                        onChange={(summary, voteByMe) => {
                          setPostsPage(current => current ? {
                            ...current,
                            items: current.items.map(item => item.id === p.id ? { ...item, likes_count: summary.likes, dislikes_count: summary.dislikes, vote_by_me: voteByMe } : item),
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