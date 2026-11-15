// src/pages/ForumThreadPage.tsx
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

  const [query, setQuery] = useState('');
  const [topicId, setTopicId] = useState<string>('');
  const [type, setType] = useState<string>('');
  const [sort, setSort] = useState<Sort>('RELEVANCE');
  const [page, setPage] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [postsRefresh, setPostsRefresh] = useState(0);
  const size = 20;
  const [isFollowing, setIsFollowing] = useState(false);

  useEffect(() => {
    if (!professorshipId) return;
    let cancelled = false;
    fetch(`/api/notifications/follows/professorships/${professorshipId}`, { credentials: 'include' })
      .then(res => (res.ok ? res.json() : { following: false }))
      .then(data => {
        if (!cancelled) setIsFollowing(Boolean(data.following));
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [professorshipId]);

  const toggleFollowProfessorship = async () => {
    if (!professorshipId) return;
    const next = !isFollowing;
    setIsFollowing(next);
    try {
      await fetch(`/api/notifications/follows/professorships/${professorshipId}`, {
        method: next ? 'POST' : 'DELETE',
        credentials: 'include',
        headers: csrfHeaders(),
      });
    } catch {
      setIsFollowing(!next);
    }
  };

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
    if (!subjectCode || query) return;
    let cancelled = false;
    setLoadingPosts(true);
    setErrorPosts(null);
    const params = new URLSearchParams();
    params.set('subject_code', subjectCode);
    params.set('professorship_id', String(professorshipId));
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
        if (!cancelled) setErrorPosts(err.message);
      })
      .finally(() => {
        if (!cancelled) setLoadingPosts(false);
      });
    return () => {
      cancelled = true;
    };
  }, [subjectCode, query, professorshipId, topicId, type, sort, page, postsRefresh]);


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

  const hasActiveFilters = Boolean(query || topicId || type);

  return (
    <div className="home-page foros-page">
      <section className="page-title compact">
        <div>
          <Link to={`/foros/m/${encodeURIComponent(forum.subject.code)}`} className="foros-breadcrumb" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <HomeIcon name="arrow-left" size={14} /> Volver al foro de {forum.subject.name}
          </Link>
          <p className="eyebrow">
            SUBFORO DE CÁTEDRA · {forum.subject.code} · {forum.subject.name}
          </p>
          <h1>{forum.name}</h1>
          <p>{forum.professors.join(', ') || 'Equipo docente'}</p>
        </div>

        <div className="action-group" style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
          <button
            type="button"
            className={`button ${isFollowing ? 'button-secondary' : 'save-plan-btn'} foros-follow-btn`}
            onClick={toggleFollowProfessorship}
            title={isFollowing ? 'Dejar de seguir cátedra' : 'Recibir notificaciones de esta cátedra'}
          >
            <HomeIcon name={isFollowing ? "bookmark" : "plus"} size={16} />
            {isFollowing ? 'Siguiendo cátedra' : 'Seguir cátedra'}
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

        {/* Barra de filtros con el patrón de InterestsStep */}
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
            subjectCode={forum.subject.code}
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
              aria-label="Filtrar por tipo de publicación"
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
          {errorPosts && <p className="inline-error-message" role="alert">Error al cargar las publicaciones de la cátedra.</p>}
        </div>

        {query ? (
          <ForumSearchResults
            query={query}
            subjectCode={forum.subject.code}
            professorshipId={professorshipId}
            topicId={topicId}
            type={type}
            sort={sort}
          />
        ) : loadingPosts ? (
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
                        {p.topic && (
                          <span className="foros-badge foros-badge--topic">{p.topic.name}</span>
                        )}
                        {!p.professorship && (
                          <span className="foros-badge foros-badge--topic">Material general</span>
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