import PageHeading from '../components/PageHeading';
// src/pages/ForosPage.tsx
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import ForumFeed from '../components/forum/ForumFeed';
import { csrfHeaders } from '../api/csrf';
import { HomeIcon, ChevronDownIcon, SearchIcon } from '../components/Icons';
import { CATEGORY_CLASS, type ForumCategory } from '../components/forum/forumCategory';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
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
const GROUPS: { category: ForumCategory; title: string }[] = [
  { category: 'OBLIGATORIA', title: 'Materias obligatorias' },
  { category: 'ELECTIVA', title: 'Materias electivas' },
];

const normalize = (s: string) => s.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '');

function plural(n: number, one: string, many: string) {
  return `${n} ${n === 1 ? one : many}`;
}

const ACADEMIC_STATE = {
  IN_PROGRESS: { label: 'Cursando', className: 'foros-state--in-progress' },
  COMPLETED: { label: 'Final pendiente', className: 'foros-state--completed' },
  RETAKEN: { label: 'Recursada', className: 'foros-state--retaken' },
};

function ForumCard({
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
    <div
      className={`home-academic-card foros-forum-card ${state?.className ?? CATEGORY_CLASS[forum.category]}`}
    >
      <Link
        to={`/foros/m/${encodeURIComponent(forum.code)}`}
        className="foros-forum-card__main"
      >
        <span className="home-icon-tile foros-cat-tile">
          <HomeIcon name="message" />
        </span>
        <span className="home-academic-card__text">
          <span className="home-eyebrow home-eyebrow--compact">{forum.code}</span>
          <strong>{forum.name}</strong>
          <span className="foros-meta">
            {state && <span className="foros-badge foros-badge--topic">{state.label}</span>}
            <span className="foros-badge foros-badge--topic">
              {plural(forum.professorships.length, 'cátedra', 'cátedras')}
            </span>
            <span className="foros-badge foros-badge--topic">
              {plural(forum.posts_count, 'publicación', 'publicaciones')}
            </span>
          </span>
        </span>
      </Link>
      {onFollow ? (
        <button
          type="button"
          className="foros-btn-sm"
          onClick={e => {
            e.preventDefault();
            e.stopPropagation();
            onFollow(forum);
          }}
          disabled={following}
          title={`Seguir foro de ${forum.name}`}
          style={{ flexShrink: 0 }}
        >
          <HomeIcon name="plus" size={14} /> Seguir
        </button>
      ) : (
        <Link
          to={`/foros/m/${encodeURIComponent(forum.code)}`}
          className="foros-forum-card__arrow"
          tabIndex={-1}
          aria-hidden="true"
        >
          <HomeIcon name="chevron" size={14} />
        </Link>
      )}
    </div>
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
  const [error, setError] = useState(false);
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState<Set<ForumCategory>>(new Set());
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
      .then(res => res.ok ? res.json() : [])
      .then(json => {
        if (!cancelled) setFollowed(json);
      })
      .catch(() => undefined);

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
  const all = useMemo(
    () => [...(data?.mine ?? []), ...(data?.others ?? [])].filter(f => f.category !== 'CBC'),
    [data],
  );

  /** Materias cuyo nombre o código coincide con lo buscado. */
  const subjectMatches = (f: SubjectForum) => !q || normalize(`${f.code} ${f.name}`).includes(q);

  /** Cátedras cuyo nombre o docentes coinciden con lo buscado (solo mientras se busca). */
  const professorshipMatches = useMemo(() => {
    if (!q) return [];
    return all.flatMap(f =>
      f.professorships
        .filter(p => normalize(`${p.name} ${p.professors.join(' ')}`).includes(q))
        .map(p => ({ forum: f, professorship: p })),
    );
  }, [all, q]);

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
        <div>
          <PageHeading eyebrow="COMUNIDAD ACADÉMICA" title="Foros" description="Consultas y materiales de tus materias, recomendados según lo que cursás y te interesa." />
        </div>
      </section>

      <div className="foros-tabs" role="tablist" aria-label="Secciones de foros">
        <button type="button" role="tab" id="tab-para-vos" aria-selected={tab === 'para-vos'} aria-controls="panel-para-vos"
          className={`foros-tabs__tab${tab === 'para-vos' ? ' foros-tabs__tab--active' : ''}`} onClick={() => selectTab('para-vos')}>
          <HomeIcon name="sparkle" size={16} /> Para vos
        </button>
        <button type="button" role="tab" id="tab-explorar" aria-selected={tab === 'explorar'} aria-controls="panel-explorar"
          className={`foros-tabs__tab${tab === 'explorar' ? ' foros-tabs__tab--active' : ''}`} onClick={() => selectTab('explorar')}>
          <HomeIcon name="grid" size={16} /> Explorar materias
        </button>
      </div>

      {tab === 'para-vos' ? (
        <section className="home-panel" role="tabpanel" id="panel-para-vos" aria-labelledby="tab-para-vos">
          <ForumFeed />
        </section>
      ) : (
      <div className="foros-explore" role="tabpanel" id="panel-explorar" aria-labelledby="tab-explorar">
      <div className="foros-status-slot" aria-live="polite">
        {/* Renderizar solo si realmente hay un error */}
        {error && (
          <div className="foros-status-slot" aria-live="polite">
            <p className="inline-error-message" role="alert">
              No se pudieron cargar los foros. Intentá nuevamente más tarde.
            </p>
          </div>
        )}
      </div>

      <section className="home-panel foros-toolbar" aria-label="Buscar foro de materia o cátedra">
        <div className="foros-search">
          <span className="foros-search__icon">
            <SearchIcon />
          </span>
          <input
            className="foros-search__input"
            type="search"
            aria-label="Buscar materia, código, cátedra o docente"
            placeholder="Buscar materia, código, cátedra o docente…"
            value={query}
            onChange={e => setQuery(e.target.value)}
          />
        </div>
      </section>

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
            <h3>No encontramos materias ni cátedras</h3>
            <p>Probá con otro nombre, código o docente.</p>
          </div>
        </section>
      ) : (
        <>
          {professorshipMatches.length > 0 && (
            <section className="home-academic" aria-labelledby="professorship-matches-title">
              <div className="home-section-heading">
                <div>
                  <p className="home-eyebrow">Subforos</p>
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
            <section className="home-academic" aria-labelledby="followed-spaces-title">
              <div className="home-section-heading">
                <div>
                  <p className="home-eyebrow">Siguiendo</p>
                  <h2 id="followed-spaces-title">Materias y cátedras que seguís</h2>
                </div>
                <p className="home-section-hint">Recibís notificaciones y su contenido está priorizado en tus recomendaciones.</p>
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
            <section className="home-academic" aria-labelledby="mine-forums-title" ref={recommendedSectionRef}>
              <div className="home-section-heading">
                <div>
                  <p className="home-eyebrow">Tu contexto académico</p>
                  <h2 id="mine-forums-title">Foros recomendados</h2>
                </div>
                <p className="home-section-hint">Foros de tus materias en curso, para recursar o con final pendiente.</p>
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
                  </div>
                </div>
              ) : (
                <div className="foros-recommended-list">
                  {mine.map(f => (
                    <ForumCard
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

          {groups.map(g => {
            if (q && g.visible.length === 0) return null;
            const expanded = Boolean(q) || open.has(g.category);
            const panelId = `foros-group-${g.category}`;
            return (
              <section key={g.category} className={`foros-group ${CATEGORY_CLASS[g.category]}`}>
                <button
                  type="button"
                  className="foros-group__header"
                  aria-expanded={expanded}
                  aria-controls={panelId}
                  onClick={() => toggle(g.category)}
                  disabled={Boolean(q)}
                >
                  <strong>{g.title}</strong>
                  <span className="foros-group__count">
                    {plural(q ? g.visible.length : g.forums.length, 'foro', 'foros')}
                    <span className={`foros-group__chevron${expanded ? ' foros-group__chevron--open' : ''}`}>
                      <ChevronDownIcon />
                    </span>
                  </span>
                </button>
                {expanded && (
                  <div id={panelId} className="foros-grid foros-group__body">
                    {g.visible.map(f => <ForumCard key={f.code} forum={f} />)}
                  </div>
                )}
              </section>
            );
          })}
        </>
      )}
      </div>
      )}
    </div>
  );
}
