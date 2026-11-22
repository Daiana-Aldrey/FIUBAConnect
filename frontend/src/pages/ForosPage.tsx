import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import ForumFeed from '../components/forum/ForumFeed';
import QuestionForm from '../components/forum/QuestionForm';
import { formatForumDate, type FeedItem, type PostSummary, type PostsPage } from '../components/forum/types';
import { http } from '../api/http';
import { csrfHeaders } from '../api/csrf';
import { HomeIcon, SearchIcon } from '../components/Icons';
import PageHeading from '../components/PageHeading';
import { CATEGORY_CLASS, type ForumCategory } from '../components/forum/forumCategory';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import { MIN_SEARCH_LENGTH, isQueryTooShort } from '../utils/search';
import '../styles/home.css';
import '../styles/planificador.css';
import '../styles/foros.css';

interface ProfessorshipSummary {
  id: number;
  name: string;
  professors: string[];
}

interface SubjectForum {
  code: string;
  name: string;
  category: ForumCategory;
  professorships: ProfessorshipSummary[];
  posts_count: number;
  academic_state: keyof typeof ACADEMIC_STATE | null;
}

interface SubjectForumsResponse {
  mine: SubjectForum[];
  others: SubjectForum[];
}

interface FollowedSpace {
  type: 'SUBJECT' | 'PROFESSORSHIP';
  code: string;
  id: number | null;
  name: string;
  subjectName: string;
  link: string;
}

/** Solapas de la portada: categorías de la carrera (sin CBC). */
const GROUPS: {
  category: ForumCategory;
  title: string;
  subtitle: string;
  icon: 'book-open' | 'compass';
  theme: 'emerald' | 'sky';
}[] = [
  {
    category: 'OBLIGATORIA',
    title: 'Materias obligatorias',
    subtitle: 'Plan de estudios común y ciclo profesional',
    icon: 'book-open',
    theme: 'emerald',
  },
  {
    category: 'ELECTIVA',
    title: 'Materias electivas',
    subtitle: 'Orientaciones, seminarios y optativas de grado',
    icon: 'compass',
    theme: 'sky',
  },
];

const normalize = (s: string) => s.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '');

function plural(n: number, one: string, many: string) {
  return `${n} ${n === 1 ? one : many}`;
}

const ACADEMIC_STATE = {
  IN_PROGRESS: { label: 'Cursando', className: 'foros-state--in-progress', dotClass: 'foros-rec-dot--progress' },
  COMPLETED: { label: 'Final pendiente', className: 'foros-state--completed', dotClass: 'foros-rec-dot--completed' },
  RETAKEN: { label: 'Recursada', className: 'foros-state--retaken', dotClass: 'foros-rec-dot--retaken' },
};

function chairsPreviewText(professorships: ProfessorshipSummary[]) {
  if (professorships.length === 0) return 'Foro General';
  const names = professorships
    .slice(0, 2)
    .map(p => p.name.replace(/^Cátedra\s+/i, ''));
  return professorships.length > 2 ? `${names.join(' · ')} (+${professorships.length - 2})` : names.join(' · ');
}

function RecommendedForumCard({
  forum,
  onFollow,
  following,
}: {
  forum: SubjectForum;
  onFollow?: (forum: SubjectForum) => void;
  following?: boolean;
}) {
  const state = forum.academic_state ? ACADEMIC_STATE[forum.academic_state] : null;
  return (
    <article className="foros-rec-card">
      <div>
        <div className="foros-rec-card__top">
          <span className="foros-code-pill foros-code-pill--emerald foros-tabular">{forum.code}</span>
          {state && (
            <span className="foros-rec-state">
              <span className={`foros-rec-dot ${state.dotClass}`} aria-hidden="true" />
              <span>{state.label}</span>
            </span>
          )}
        </div>

        <h3 className="foros-rec-card__title">{forum.name}</h3>
        <p className="foros-rec-card__chairs">
          Cátedras activas: <span>{chairsPreviewText(forum.professorships)}</span>
        </p>
      </div>

      <div className="foros-rec-card__footer">
        <span className="foros-rec-card__count foros-tabular">
          {plural(forum.posts_count, 'publicación', 'publicaciones')}
        </span>

        <div className="foros-rec-card__actions">
          {onFollow && (
            <button
              type="button"
              className="foros-btn-follow-outline"
              onClick={() => onFollow(forum)}
              disabled={following}
              title={`Seguir foro de ${forum.name}`}
            >
              <HomeIcon name="plus" size={13} />
              <span>Seguir</span>
            </button>
          )}
          <Link
            to={`/foros/m/${encodeURIComponent(forum.code)}`}
            className="foros-btn-primary-sm"
          >
            <span>Ver foro</span>
            <HomeIcon name="arrow-right" size={13} />
          </Link>
        </div>
      </div>
    </article>
  );
}

function ExploreSubjectCard({
  forum,
  theme,
  followed,
  following,
  onFollow,
}: {
  forum: SubjectForum;
  theme: 'emerald' | 'sky';
  followed: boolean;
  following: boolean;
  onFollow: (forum: SubjectForum) => void;
}) {
  return (
    <article className="foros-explore-card">
      <div>
        <div className="foros-explore-card__top">
          <span className={`foros-code-pill foros-code-pill--${theme} foros-tabular`}>
            {forum.code}
          </span>
          <span className="foros-explore-card__posts foros-tabular">
            {plural(forum.posts_count, 'publicación', 'publicaciones')}
          </span>
        </div>

        <h4 className="foros-explore-card__title">{forum.name}</h4>
        <p className="foros-explore-card__chairs">
          Cátedras: {chairsPreviewText(forum.professorships)}
        </p>
      </div>

      <div className="foros-explore-card__footer">
        <span className="foros-explore-card__meta foros-tabular">
          {plural(forum.professorships.length, 'cátedra', 'cátedras')}
        </span>

        <div className="foros-explore-card__actions">
          <button
            type="button"
            className="foros-btn-follow-outline"
            onClick={() => onFollow(forum)}
            disabled={followed || following}
            title={followed ? `Ya seguís ${forum.name}` : `Seguir materia ${forum.name}`}
          >
            {!followed && <HomeIcon name="plus" size={13} />}
            <span>{followed ? 'Siguiendo' : 'Seguir materia'}</span>
          </button>

          <Link
            to={`/foros/m/${encodeURIComponent(forum.code)}`}
            className="foros-explore-card__link"
          >
            <span>Ver foro</span>
            <HomeIcon name="chevron" size={14} />
          </Link>
        </div>
      </div>
    </article>
  );
}

type ForosTab = 'para-vos' | 'explorar';

export default function ForosPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab: ForosTab = searchParams.get('tab') === 'explorar' ? 'explorar' : 'para-vos';
  const selectTab = (next: ForosTab) => setSearchParams(next === 'para-vos' ? {} : { tab: next }, { replace: true });
  const [data, setData] = useState<SubjectForumsResponse | null>(null);
  const [followed, setFollowed] = useState<FollowedSpace[]>([]);
  const [followingCode, setFollowingCode] = useState<string | null>(null);
  const [feedback, setFeedback] = useAutoDismiss<string | null>(null, 3000);
  const [actionError, setActionError] = useAutoDismiss<string | null>(null, 4000);
  const [loading, setLoading] = useState(true);
  const [followsLoading, setFollowsLoading] = useState(true);
  const [error, setError] = useState(false);
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState<Set<ForumCategory>>(new Set());
  const [feedItems, setFeedItems] = useState<FeedItem[]>([]);
  const [feedSubjectFilter, setFeedSubjectFilter] = useState<string>('ALL');
  const [unansweredQuestions, setUnansweredQuestions] = useState<PostSummary[]>([]);
  const [unansweredTotal, setUnansweredTotal] = useState(0);
  const [unansweredLoading, setUnansweredLoading] = useState(true);
  const [showCompose, setShowCompose] = useState(false);
  const [lastCreatedPostId, setLastCreatedPostId] = useState<number | null>(null);
  const recommendedSectionRef = useRef<HTMLElement | null>(null);
  const anchorTopRef = useRef<number | null>(null);

  useLayoutEffect(() => {
    if (anchorTopRef.current !== null && recommendedSectionRef.current) {
      const newTop = recommendedSectionRef.current.getBoundingClientRect().top;
      const delta = newTop - anchorTopRef.current;
      if (Math.abs(delta) > 1) {
        window.scrollBy({ top: delta, behavior: 'instant' });
      }
      anchorTopRef.current = null;
    }
  }, [followed]);

  const loadUnanswered = useCallback(async (signal?: AbortSignal) => {
    setUnansweredLoading(true);
    try {
      const res = await http.get<PostsPage>('/api/forums/posts/unanswered-followed?size=4', { signal });
      if (!signal?.aborted) {
        setUnansweredQuestions(Array.isArray(res.items) ? res.items : []);
        setUnansweredTotal(typeof res.total_elements === 'number' ? res.total_elements : 0);
      }
    } catch {
      if (!signal?.aborted) {
        setUnansweredQuestions([]);
        setUnansweredTotal(0);
      }
    } finally {
      if (!signal?.aborted) setUnansweredLoading(false);
    }
  }, []);

  useEffect(() => {
    if (followsLoading) return;
    if (followed.length === 0) {
      setUnansweredQuestions([]);
      setUnansweredTotal(0);
      setUnansweredLoading(false);
      return;
    }
    const controller = new AbortController();
    void loadUnanswered(controller.signal);
    return () => controller.abort();
  }, [followsLoading, followed, loadUnanswered]);

  useEffect(() => {
    let cancelled = false;
    fetch('/api/forums/subject-forums', { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error();
        return res.json() as Promise<SubjectForumsResponse>;
      })
      .then(json => {
        if (!cancelled) setData(json);
      })
      .catch(() => {
        if (!cancelled) setError(true);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    fetch('/api/notifications/follows/mine', { credentials: 'include' })
      .then(res => (res.ok ? res.json() : []))
      .then(json => {
        if (!cancelled) setFollowed(Array.isArray(json) ? json : []);
      })
      .catch(() => undefined)
      .finally(() => {
        if (!cancelled) setFollowsLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

  const handleFollowSubjectForum = async (forum: SubjectForum) => {
    setFollowingCode(forum.code);
    try {
      const res = await fetch(`/api/notifications/follows/subjects/${encodeURIComponent(forum.code)}`, {
        method: 'POST',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      if (res.ok) {
        if (recommendedSectionRef.current) {
          anchorTopRef.current = recommendedSectionRef.current.getBoundingClientRect().top;
        }
        setFollowed(prev => [
          ...prev,
          {
            type: 'SUBJECT',
            code: forum.code,
            id: null,
            name: forum.name,
            subjectName: forum.name,
            link: `/foros/m/${encodeURIComponent(forum.code)}`,
          },
        ]);
        setFeedback(`Ahora seguís el foro de ${forum.name}`);
      } else {
        setActionError(`No se pudo seguir el foro de ${forum.name}. Intentá nuevamente.`);
      }
    } catch {
      setActionError(`Error de conexión al intentar seguir el foro de ${forum.name}.`);
    } finally {
      setFollowingCode(null);
    }
  };

  const handleUnfollowSpace = async (space: FollowedSpace) => {
    try {
      const url = space.type === 'SUBJECT'
        ? `/api/notifications/follows/subjects/${encodeURIComponent(space.code)}`
        : `/api/notifications/follows/professorships/${space.id}`;
      const res = await fetch(url, {
        method: 'DELETE',
        credentials: 'include',
        headers: csrfHeaders(),
      });
      if (res.ok) {
        setFollowed(prev => prev.filter(f => !(f.type === space.type && (space.id ? f.id === space.id : f.code === space.code))));
        setFeedback(`Dejaste de seguir ${space.name}`);
      } else {
        setActionError(`No se pudo dejar de seguir ${space.name}.`);
      }
    } catch {
      setActionError(`Error de conexión al intentar dejar de seguir ${space.name}.`);
    }
  };

  const followedSubjectCodes = useMemo(
    () => new Set(followed.filter(f => f.type === 'SUBJECT').map(f => f.code)),
    [followed],
  );

  const q = normalize(query.trim());
  const searchTooShort = isQueryTooShort(query);
  const all = useMemo(
    () => [...(data?.mine ?? []), ...(data?.others ?? [])].filter(f => f.category !== 'CBC'),
    [data],
  );

  const subjectNameByCode = useMemo(() => {
    const map: Record<string, string> = {};
    for (const f of all) map[f.code] = f.name;
    for (const f of followed) {
      if (f.code && f.subjectName) map[f.code] = f.subjectName;
    }
    return map;
  }, [all, followed]);

  const contextSubjects = useMemo(() => {
    const map = new Map<string, { code: string; name: string }>();
    for (const f of followed) {
      if (f.code && !map.has(f.code)) {
        map.set(f.code, {
          code: f.code,
          name: f.type === 'SUBJECT' ? f.name : (f.subjectName || f.name),
        });
      }
    }
    for (const f of data?.mine ?? []) {
      if (f.category !== 'CBC' && !map.has(f.code)) {
        map.set(f.code, { code: f.code, name: f.name });
      }
    }
    return Array.from(map.values());
  }, [followed, data]);

  const feedCountBySubject = useMemo(() => {
    const counts = new Map<string, number>();
    for (const item of feedItems) {
      const code = item.post.subject.code;
      counts.set(code, (counts.get(code) ?? 0) + 1);
    }
    return counts;
  }, [feedItems]);

  const composeSubjects = useMemo(() => {
    const map = new Map<string, { code: string; name: string }>();
    for (const s of contextSubjects) {
      map.set(s.code, s);
    }
    for (const f of all) {
      if (!map.has(f.code)) {
        map.set(f.code, { code: f.code, name: f.name });
      }
    }
    return Array.from(map.values());
  }, [contextSubjects, all]);

  /** Materias cuyo nombre o código coincide con lo buscado. */
  const subjectMatches = (f: SubjectForum) =>
    !q || (!searchTooShort && normalize(`${f.code} ${f.name}`).includes(q));

  /** Cátedras cuyo nombre o docentes coinciden con lo buscado (solo mientras se busca). */
  const professorshipMatches = useMemo(() => {
    if (!q || searchTooShort) return [];
    return all.flatMap(f =>
      f.professorships
        .filter(p => normalize(`${p.name} ${p.professors.join(' ')}`).includes(q))
        .map(p => ({ forum: f, professorship: p })),
    );
  }, [all, q, searchTooShort]);

  const toggle = (category: ForumCategory) =>
    setOpen(current => {
      const next = new Set(current);
      if (next.has(category)) next.delete(category);
      else next.add(category);
      return next;
    });

  const mine = (data?.mine ?? [])
    .filter(f => f.category !== 'CBC')
    .filter(f => !followedSubjectCodes.has(f.code))
    .filter(subjectMatches);
  const groups = GROUPS.map(g => ({ ...g, forums: (data?.others ?? []).filter(f => f.category === g.category) }))
    .filter(g => g.forums.length > 0)
    .map(g => ({ ...g, visible: g.forums.filter(subjectMatches) }));
  const nothingFound = Boolean(q) && mine.length === 0 && professorshipMatches.length === 0
    && groups.every(g => g.visible.length === 0);

  return (
    <div className="home-page foros-page">
      {feedback && (
        <div className="toast-notification toast-notification--success" role="status">
          {feedback}
        </div>
      )}
      {actionError && (
        <div className="toast-notification toast-notification--error" role="alert">
          {actionError}
        </div>
      )}

      <section className="page-title compact">
        <PageHeading
          eyebrow="Comunidad académica"
          title="Foros"
          description="Consultas y materiales de tus materias, recomendados según lo que cursás y te interesa."
        />
        <div className="action-group">
          <button
            type="button"
            className="button save-plan-btn foros-new-post-btn"
            onClick={() => setShowCompose(prev => !prev)}
          >
            <HomeIcon name="plus" size={16} />
            {showCompose ? 'Cerrar formulario' : 'Nueva publicación'}
          </button>
        </div>
      </section>

      {lastCreatedPostId && !showCompose && (
        <div className="foros-in-progress-callout" role="status">
          <p>
            <strong>Tu publicación ya está disponible en el foro.</strong> Podés abrirla para revisarla o agregar más detalles.
          </p>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <Link to={`/foros/p/${lastCreatedPostId}`} className="foros-btn-primary-sm">
              <span>Ver publicación</span>
              <HomeIcon name="arrow-right" size={13} />
            </Link>
            <button
              type="button"
              className="foros-btn-follow-outline"
              onClick={() => setLastCreatedPostId(null)}
              aria-label="Cerrar aviso"
            >
              <HomeIcon name="x" size={13} />
            </button>
          </div>
        </div>
      )}

      {showCompose && (
        <section className="home-panel" aria-label="Crear nueva publicación en el foro">
          <header className="home-panel__header">
            <div>
              <p className="home-eyebrow">Participá en la comunidad</p>
              <h2>Nueva publicación</h2>
            </div>
          </header>
          <QuestionForm
            availableSubjects={composeSubjects}
            initialSubjectCode={feedSubjectFilter !== 'ALL' ? feedSubjectFilter : undefined}
            onCancel={() => setShowCompose(false)}
            onSuccess={postId => {
              setShowCompose(false);
              setLastCreatedPostId(postId);
              setFeedback('¡Publicación compartida con la comunidad!');
            }}
          />
        </section>
      )}

      <div className="foros-tabs-bar">
        <div className="foros-tabs" role="tablist" aria-label="Secciones de foros">
          <button
            type="button"
            role="tab"
            id="tab-para-vos"
            aria-selected={tab === 'para-vos'}
            aria-controls="panel-para-vos"
            className={`foros-tabs__tab${tab === 'para-vos' ? ' foros-tabs__tab--active' : ''}`}
            onClick={() => selectTab('para-vos')}
          >
            <HomeIcon name="sparkle" size={16} />
            <span>Para vos</span>
          </button>
          <button
            type="button"
            role="tab"
            id="tab-explorar"
            aria-selected={tab === 'explorar'}
            aria-controls="panel-explorar"
            className={`foros-tabs__tab${tab === 'explorar' ? ' foros-tabs__tab--active' : ''}`}
            onClick={() => selectTab('explorar')}
          >
            <HomeIcon name="grid" size={16} />
            <span>Explorar materias</span>
          </button>
        </div>

        <span className="foros-tabs-bar__hint">
          {tab === 'para-vos'
            ? 'Mostrando actividad de tus materias habilitadas'
            : 'Explorá todos los foros por plan de estudios'}
        </span>
      </div>

      {tab === 'para-vos' ? (
        <div className="foros-feed-layout" role="tabpanel" id="panel-para-vos" aria-labelledby="tab-para-vos">
          <div className="foros-feed-main">
            <ForumFeed
              showFilterBar
              subjectFilter={feedSubjectFilter}
              onSubjectFilterChange={setFeedSubjectFilter}
              subjectNameByCode={subjectNameByCode}
              onItemsLoaded={setFeedItems}
            />
          </div>

          <aside className="foros-feed-aside" aria-label="Contexto del foro">
            <section className="foros-widget">
              <div className="foros-widget__header">
                <h2>Tus materias</h2>
                <button
                  type="button"
                  className="foros-widget__link"
                  onClick={() => selectTab('explorar')}
                >
                  <HomeIcon name="plus" size={13} />
                  <span>Explorar</span>
                </button>
              </div>

              <div className="foros-widget__list">
                <button
                  type="button"
                  className={`foros-widget-item${feedSubjectFilter === 'ALL' ? ' foros-widget-item--active' : ''}`}
                  onClick={() => setFeedSubjectFilter('ALL')}
                >
                  <span className="foros-widget-item__name">Todas las materias</span>
                  <span className="foros-widget-item__count foros-tabular">{feedItems.length}</span>
                </button>

                {contextSubjects.map(subj => {
                  const active = feedSubjectFilter === subj.code;
                  const count = feedCountBySubject.get(subj.code) ?? 0;
                  return (
                    <button
                      key={subj.code}
                      type="button"
                      className={`foros-widget-item${active ? ' foros-widget-item--active' : ''}`}
                      onClick={() => setFeedSubjectFilter(active ? 'ALL' : subj.code)}
                    >
                      <span className="foros-widget-item__name">
                        {subj.name} <span className="foros-widget-item__code">· {subj.code}</span>
                      </span>
                      <span className="foros-widget-item__count foros-tabular">{count}</span>
                    </button>
                  );
                })}

                {!loading && !followsLoading && contextSubjects.length === 0 && (
                  <p className="foros-widget__empty">
                    Todavía no seguís materias.{' '}
                    <button type="button" className="foros-widget__inline-link" onClick={() => selectTab('explorar')}>
                      Explorar foros
                    </button>
                  </p>
                )}
              </div>
            </section>

            <section className="foros-widget">
              <div className="foros-widget__header">
                <div className="foros-widget__title-dot">
                  <span className="foros-amber-dot" aria-hidden="true" />
                  <h2>Consultas para ayudar</h2>
                </div>
                <span className="foros-amber-count foros-tabular">{unansweredTotal}</span>
              </div>

              <p className="foros-widget__sub">
                Compañeros de los foros que seguís que todavía no recibieron respuesta:
              </p>

              {!followsLoading && followed.length === 0 ? (
                <div className="foros-help-done">
                  <HomeIcon name="bookmark" size={16} />
                  <span>Seguí materias o cátedras para ver consultas sin respuesta de tus compañeros.</span>
                </div>
              ) : unansweredLoading ? (
                <p className="foros-widget__empty">Buscando consultas sin respuesta…</p>
              ) : unansweredQuestions.length === 0 ? (
                <div className="foros-help-done">
                  <HomeIcon name="check-circle" size={16} />
                  <span>¡Todas las consultas de los foros que seguís ya tienen al menos una respuesta!</span>
                </div>
              ) : (
                <div className="foros-help-list">
                  {unansweredQuestions.slice(0, 4).map(post => (
                    <Link
                      key={post.id}
                      to={`/foros/p/${post.id}`}
                      className="foros-help-card"
                    >
                      <div className="foros-help-card__top">
                        <span className="foros-help-card__subject">{post.subject.name}</span>
                        <span className="foros-help-card__date">{formatForumDate(post.created_at)}</span>
                      </div>
                      <p className="foros-help-card__title">{post.title}</p>
                      <div className="foros-help-card__bottom">
                        <span>Por {post.author.name}</span>
                        <span className="foros-help-card__cta">Responder →</span>
                      </div>
                    </Link>
                  ))}
                </div>
              )}
            </section>
          </aside>
        </div>
      ) : (
        <div className="foros-explore" role="tabpanel" id="panel-explorar" aria-labelledby="tab-explorar">
          {error && (
            <div className="foros-status-slot" aria-live="polite">
              <p className="inline-error-message" role="alert">
                No se pudieron cargar los foros. Intentá nuevamente más tarde.
              </p>
            </div>
          )}

          <div className="foros-search foros-search--explore" aria-label="Buscar foro de materia o cátedra">
            <span className="foros-search__icon">
              <SearchIcon size={18} />
            </span>
            <input
              className="foros-search__input foros-search__input--explore"
              type="search"
              aria-label="Buscar materia, código, cátedra o docente"
              placeholder="Buscar materia, código, cátedra o docente..."
              value={query}
              onChange={e => setQuery(e.target.value)}
            />
            {query && (
              <button
                type="button"
                className="foros-search__clear"
                onClick={() => setQuery('')}
                aria-label="Limpiar búsqueda de materias"
              >
                <HomeIcon name="x" size={16} />
              </button>
            )}
          </div>

          {loading ? (
            <section className="home-panel">
              <div className="home-empty">
                <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="message" size={24} /></span>
                <h3>Cargando foros…</h3>
              </div>
            </section>
          ) : nothingFound ? (
            <section className="home-panel">
              <div className="home-empty">
                <span className="home-icon-tile home-icon-tile--blue"><HomeIcon name="search" size={24} /></span>
                <h3>
                  {searchTooShort
                    ? `Escribí al menos ${MIN_SEARCH_LENGTH} caracteres para buscar`
                    : 'No encontramos materias ni cátedras'}
                </h3>
                <p>
                  {searchTooShort
                    ? `Ingresá al menos ${MIN_SEARCH_LENGTH} letras para buscar por materia, código, cátedra o docente.`
                    : 'Probá con otro nombre, código o docente.'}
                </p>
              </div>
            </section>
          ) : (
            <>
              {professorshipMatches.length > 0 && (
                <section className="foros-explore-section" aria-labelledby="professorship-matches-title">
                  <div className="foros-explore-section__head">
                    <div>
                      <p className="foros-explore-section__eyebrow">Subforos</p>
                      <h2 id="professorship-matches-title">Cátedras</h2>
                    </div>
                  </div>
                  <div className="foros-grid">
                    {professorshipMatches.map(({ forum, professorship }) => (
                      <Link
                        key={professorship.id}
                        to={`/foros/c/${professorship.id}`}
                        className={`home-academic-card foros-subforum-card ${CATEGORY_CLASS[forum.category]}`}
                      >
                        <span className="home-icon-tile foros-cat-tile"><HomeIcon name="people" /></span>
                        <span className="home-academic-card__text">
                          <span className="home-eyebrow home-eyebrow--compact">{forum.code} · {forum.name}</span>
                          <strong>{professorship.name}</strong>
                          <span>{professorship.professors.join(', ') || 'Docentes a confirmar'}</span>
                        </span>
                        <HomeIcon name="chevron" size={14} />
                      </Link>
                    ))}
                  </div>
                </section>
              )}

              {followed.length > 0 && !q && (
                <section className="foros-explore-section" aria-labelledby="followed-spaces-title">
                  <div className="foros-explore-section__head">
                    <div>
                      <p className="foros-explore-section__eyebrow">Siguiendo</p>
                      <h2 id="followed-spaces-title">Materias y cátedras que seguís</h2>
                    </div>
                    <p className="foros-explore-section__hint">
                      Recibís notificaciones y su contenido está priorizado en tus recomendaciones.
                    </p>
                  </div>

                  <div className="foros-followed-list">
                    {followed.map(space => {
                      const chairCleanName = space.name.replace(/^Cátedra\s+/i, '');
                      const displayName = space.type === 'PROFESSORSHIP'
                        ? `${space.subjectName} · Cátedra: ${chairCleanName}`
                        : space.name;

                      return (
                        <div key={`${space.type}-${space.id || space.code}`} className="foros-followed-row">
                          <Link to={space.link} className="foros-followed-main" title={`Ir al foro de ${displayName}`}>
                            <span className="home-icon-tile home-icon-tile--green" style={{ flexShrink: 0 }}>
                              <HomeIcon name={space.type === 'PROFESSORSHIP' ? 'people' : 'bookmark'} />
                            </span>

                            <div className="foros-followed-info">
                              <span className="foros-followed-type">
                                {space.type === 'PROFESSORSHIP' ? 'Cátedra' : 'Materia'}
                              </span>
                              <div className="foros-followed-title-row">
                                <strong className="foros-followed-name">{displayName}</strong>
                                <span className="foros-followed-chevron">
                                  <HomeIcon name="chevron" size={14} />
                                </span>
                              </div>
                            </div>
                          </Link>

                          <button
                            type="button"
                            className="btn-unfollow"
                            onClick={() => handleUnfollowSpace(space)}
                            title={`Dejar de seguir ${displayName}`}
                          >
                            Dejar de seguir
                          </button>
                        </div>
                      );
                    })}
                  </div>
                </section>
              )}

              {((data?.mine && data.mine.length > 0) || !q) && (
                <section className="foros-explore-section" aria-labelledby="mine-forums-title" ref={recommendedSectionRef}>
                  <div className="foros-explore-section__head">
                    <div>
                      <p className="foros-explore-section__eyebrow">Tu contexto académico</p>
                      <h2 id="mine-forums-title">Foros recomendados</h2>
                    </div>
                    <div className="foros-explore-section__right">
                      <Link to="/situacion-academica" className="foros-situacion-link">
                        <HomeIcon name="book-open" size={14} />
                        <span>Situación académica</span>
                      </Link>
                    </div>
                  </div>
                  {mine.length === 0 ? (
                    <div className="home-panel">
                      <div className="home-empty home-empty--compact">
                        <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="grid" size={22} /></span>
                        <h3>{data?.mine && data.mine.length > 0 ? 'Ya seguís todos tus foros recomendados' : 'No tenés foros recomendados'}</h3>
                        <p>
                          {data?.mine && data.mine.length > 0
                            ? 'Encontrás el acceso rápido y novedades en la sección de materias que seguís.'
                            : 'Actualizá tus materias en Situación académica para ver recomendaciones.'}
                        </p>
                        {!(data?.mine && data.mine.length > 0) && (
                          <Link to="/situacion-academica" className="button" style={{ textDecoration: 'none', marginTop: 6 }}>
                            Ir a Situación académica
                          </Link>
                        )}
                      </div>
                    </div>
                  ) : (
                    <div className="foros-rec-grid">
                      {mine.map(f => (
                        <RecommendedForumCard
                          key={f.code}
                          forum={f}
                          onFollow={handleFollowSubjectForum}
                          following={followingCode === f.code}
                        />
                      ))}
                    </div>
                  )}
                </section>
              )}

              <div className="foros-accordions">
                {groups.map(g => {
                  if (q && g.visible.length === 0) return null;
                  const expanded = Boolean(q) || open.has(g.category);
                  const panelId = `foros-group-${g.category}`;
                  return (
                    <section key={g.category} className={`foros-accordion foros-accordion--${g.theme}`}>
                      <button
                        type="button"
                        className="foros-accordion__header"
                        aria-expanded={expanded}
                        aria-controls={panelId}
                        onClick={() => toggle(g.category)}
                        disabled={Boolean(q)}
                      >
                        <div className="foros-accordion__left">
                          <span className="foros-accordion__icon">
                            <HomeIcon name={g.icon} size={17} />
                          </span>
                          <div>
                            <strong>{g.title}</strong>
                            <span>{g.subtitle}</span>
                          </div>
                        </div>

                        <div className="foros-accordion__right">
                          <span className="foros-accordion__count foros-tabular">
                            {q
                              ? plural(g.visible.length, 'resultado', 'resultados')
                              : plural(g.forums.length, 'foro', 'foros')}
                          </span>
                          <span className={`foros-group__chevron${expanded ? ' foros-group__chevron--open' : ''}`}>
                            <HomeIcon name="chevron-down" size={18} />
                          </span>
                        </div>
                      </button>
                      {expanded && (
                        <div id={panelId} className="foros-accordion__body">
                          <div className="foros-explore-grid">
                            {g.visible.map(f => (
                              <ExploreSubjectCard
                                key={f.code}
                                forum={f}
                                theme={g.theme}
                                followed={followedSubjectCodes.has(f.code)}
                                following={followingCode === f.code}
                                onFollow={handleFollowSubjectForum}
                              />
                            ))}
                          </div>
                        </div>
                      )}
                    </section>
                  );
                })}
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
}
