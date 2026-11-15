import PageHeading from '../components/PageHeading';
// src/pages/SubjectForumPage.tsx
import { useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { http } from '../api/http';
import ForumSearchInput from '../components/forum/ForumSearchInput';
import ForumSearchResults, { type Sort } from '../components/forum/ForumSearchResults';
import ForumTopicTags from '../components/forum/ForumTopicTags';
import PostCard from '../components/forum/PostCard';
import QuestionForm from '../components/forum/QuestionForm';
import type { PostsPage } from '../components/forum/types';
import { ChevronDownIcon, HomeIcon } from '../components/Icons';
import { type ForumCategory } from '../components/forum/forumCategory';
import '../styles/home.css';
import '../styles/planificador.css';
import '../styles/foros.css';

type ProfessorshipForum = { id: number; name: string; professors: string[]; posts_count: number };
type SubjectForum = { code: string; name: string; category: ForumCategory; academic_state?: string | null };

const PAGE_SIZE = 10;

export default function SubjectForumPage() {
  const { subjectCode } = useParams();
  const [searchParams] = useSearchParams();
  const [postsPage, setPostsPage] = useState<PostsPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [query, setQuery] = useState('');
  // Permite llegar filtrado desde un #tag del detalle (/foros/m/:code?tag=slug).
  const [tag, setTag] = useState(() => searchParams.get('tag') ?? '');
  const [type, setType] = useState<string>('');
  const [sort, setSort] = useState<Sort>('RELEVANCE');
  const [page, setPage] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [postsRefresh, setPostsRefresh] = useState(0);
  const [forum, setForum] = useState<SubjectForum | null>(null);
  const [professorships, setProfessorships] = useState<ProfessorshipForum[] | null>(null);
  const [isFollowing, setIsFollowing] = useState(false);

  useEffect(() => {
    if (!subjectCode) return;
    let cancelled = false;
    const code = encodeURIComponent(subjectCode);
    http.get<SubjectForum>(`/api/forums/subject-forums/${code}`)
      .then(json => { if (!cancelled) setForum(json); })
      .catch(() => undefined);
    http.get<ProfessorshipForum[]>(`/api/forums/subjects/${code}/professorships`)
      .then(json => { if (!cancelled) setProfessorships(json); })
      .catch(() => { if (!cancelled) setProfessorships([]); });
    http.get<{ following: boolean }>(`/api/notifications/follows/subjects/${code}`)
      .then(data => { if (!cancelled) setIsFollowing(Boolean(data.following)); })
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
      const url = `/api/notifications/follows/subjects/${encodeURIComponent(subjectCode)}`;
      await (next ? http.post(url) : http.delete(url));
    } catch {
      setIsFollowing(!next);
    }
  };

  useEffect(() => {
    if (!subjectCode || query) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    const params = new URLSearchParams({
      subject_code: subjectCode,
      page: String(page),
      size: String(PAGE_SIZE),
      sort,
    });
    if (tag) params.set('tag', tag);
    if (type) params.set('type', type);

    http.get<PostsPage>(`/api/forums/posts?${params}`, { fallbackError: 'Error al cargar publicaciones' })
      .then(json => { if (!cancelled) setPostsPage(json); })
      .catch(err => { if (!cancelled) setError(err.message); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => {
      cancelled = true;
    };
  }, [subjectCode, query, tag, type, sort, page, postsRefresh]);

  const selectTag = (slug: string) => {
    setTag(current => (current === slug ? '' : slug));
    setQuery('');
    setPage(0);
  };

  const subjectName = forum?.name || postsPage?.items[0]?.subject.name || `Materia ${subjectCode}`;
  const hasActiveFilters = Boolean(query || tag || type);

  return (
    <div className="home-page foros-page">
      <section className="page-title compact">
        <div>
          <Link to="/foros" className="foros-breadcrumb">
            <HomeIcon name="arrow-left" size={14} /> Todos los foros
          </Link>
          <PageHeading eyebrow={<> FORO GENERAL · {subjectCode} </>} title={subjectName} />
        </div>

        <div className="action-group">
          <button
            type="button"
            className={`button ${isFollowing ? 'button-secondary' : 'save-plan-btn'} foros-follow-btn`}
            onClick={toggleFollowSubject}
            title={isFollowing ? 'Dejar de seguir materia' : 'Recibir notificaciones de esta materia'}
          >
            <HomeIcon name={isFollowing ? 'bookmark' : 'plus'} size={16} />
            {isFollowing ? 'Siguiendo' : 'Seguir materia'}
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
          <p>
            <strong>Estás cursando esta materia.</strong> Seguila para enterarte de nuevas consultas y materiales.
          </p>
          <button type="button" className="foros-btn-sm" onClick={toggleFollowSubject}>
            <HomeIcon name="plus" size={14} /> Seguir
          </button>
        </div>
      )}

      {showForm && subjectCode && (
        <section className="home-panel" aria-label="Crear nueva publicación en la materia">
          <header className="home-panel__header">
            <h2>Publicar en {subjectName}</h2>
          </header>
          <QuestionForm
            preselectedSubjectCode={subjectCode}
            availableProfessorships={professorships ?? undefined}
            onCancel={() => setShowForm(false)}
            onSuccess={() => {
              setShowForm(false);
              setPage(0);
              setPostsRefresh(refresh => refresh + 1);
            }}
          />
        </section>
      )}

      {professorships && professorships.length > 0 && (
        <nav className="foros-chip-row" aria-label="Cátedras de la materia">
          <span className="foros-chip-row__label">Cátedras</span>
          {professorships.map(p => (
            <Link
              key={p.id}
              to={`/foros/c/${p.id}`}
              className="foros-chip"
              title={p.professors.length > 0 ? p.professors.join(', ') : 'Docentes a confirmar'}
            >
              {p.name}
              <span className="foros-chip__count">{p.posts_count}</span>
            </Link>
          ))}
        </nav>
      )}

      <section className="home-panel" aria-labelledby="subject-posts-heading">
        <header className="home-panel__header">
          <h2 id="subject-posts-heading">Publicaciones</h2>
          {hasActiveFilters && (
            <button
              type="button"
              className="home-text-button"
              onClick={() => {
                setQuery('');
                setTag('');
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
              if (!value) setType(current => (current === 'ANSWER' ? '' : current));
            }}
            placeholder="Buscar consultas, respuestas y materiales en este foro…"
          />
          {!query && <ForumTopicTags subjectCode={subjectCode ?? ''} value={tag} onChange={selectTag} />}
        </div>

        <div className="foros-filters">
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
            <span className="foros-select-icon"><ChevronDownIcon /></span>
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
            <span className="foros-select-icon"><ChevronDownIcon /></span>
          </div>
        </div>

        <div className="foros-status-slot" aria-live="polite">
          {error && <p className="inline-error-message" role="alert">{error}</p>}
        </div>

        {query ? (
          <ForumSearchResults query={query} subjectCode={subjectCode ?? ''} type={type} sort={sort} />
        ) : loading ? (
          <div className="home-empty home-empty--compact">
            <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="message" size={22} /></span>
            <h3>Cargando publicaciones…</h3>
          </div>
        ) : !postsPage || postsPage.items.length === 0 ? (
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--warm"><HomeIcon name="bookmark" size={24} /></span>
            <h3>No hay publicaciones para mostrar</h3>
            <p>
              {hasActiveFilters
                ? 'Probá quitando alguno de los filtros activos.'
                : 'Aún no se registraron consultas ni apuntes en esta materia. ¡Sé quien inaugure el foro!'}
            </p>
          </div>
        ) : (
          <>
            <div className="foros-list">
              {postsPage.items.map(p => (
                <PostCard
                  key={p.id}
                  post={p}
                  activeTag={tag}
                  onTagClick={selectTag}
                  onRated={(id, likes, dislikes, voteByMe) => setPostsPage(current => current ? {
                    ...current,
                    items: current.items.map(item => item.id === id
                      ? { ...item, likes_count: likes, dislikes_count: dislikes, vote_by_me: voteByMe }
                      : item),
                  } : current)}
                />
              ))}
            </div>

            {postsPage.total_pages > 1 && (
              <footer className="foros-pagination">
                <span className="foros-pagination__info">
                  Página {postsPage.page + 1} de {postsPage.total_pages} ({postsPage.total_elements}{' '}
                  {postsPage.total_elements === 1 ? 'resultado' : 'resultados'})
                </span>
                <div className="foros-pagination__actions">
                  <button type="button" className="btn btn--secondary" disabled={page === 0}
                    onClick={() => setPage(p => Math.max(0, p - 1))}>
                    Anterior
                  </button>
                  <button type="button" className="btn btn--secondary" disabled={page + 1 >= postsPage.total_pages}
                    onClick={() => setPage(p => p + 1)}>
                    Siguiente
                  </button>
                </div>
              </footer>
            )}
          </>
        )}
      </section>
    </div>
  );
}
