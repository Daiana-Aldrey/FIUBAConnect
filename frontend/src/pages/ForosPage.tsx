// src/pages/ForosPage.tsx
import { useEffect, useState, useMemo } from 'react';
import { Link } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import { SearchIcon } from '../components/Icons';
import '../styles/home.css';
import '../styles/planificador.css';
import '../styles/foros.css';

interface ForumDto {
  id: number;
  name: string;
  subject: { code: string; name: string };
  professors: string[];
  posts_count: number;
}

interface ForumsResponse {
  mine: ForumDto[];
  others: ForumDto[];
}

export default function ForosPage() {
  const [data, setData] = useState<ForumsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');

  useEffect(() => {
    let cancelled = false;
    fetch('/api/forums/professorships', { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error('Error al cargar foros');
        return res.json() as Promise<ForumsResponse>;
      })
      .then(json => {
        if (!cancelled) {
          setData(json);
          setLoading(false);
        }
      })
      .catch(err => {
        if (!cancelled) {
          setError(err.message);
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const normalize = (s: string) =>
    s.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '');

  const filtered = useMemo(() => {
    if (!data) return { mine: [], others: [] };
    const q = normalize(query.trim());
    const filterList = (list: ForumDto[]) => {
      if (!q) return list;
      return list.filter(f => {
        const hay = [f.name, f.subject.code, f.subject.name, f.professors.join(' ')].join(' ');
        return normalize(hay).includes(q);
      });
    };
    return { mine: filterList(data.mine), others: filterList(data.others) };
  }, [data, query]);

  const empty = !data || (data.mine.length === 0 && data.others.length === 0);

  return (
    <div className="home-page foros-page">
      <section className="page-title compact">
        <div>
          <p className="eyebrow">COMUNIDAD ACADÉMICA</p>
          <h1>Foros de cátedra</h1>
          <p>Resolvé dudas, compartí apuntes y conectate con estudiantes de tus materias.</p>
        </div>
      </section>

      {error && (
        <p className="toast-notification toast-notification--error" role="alert">
          No se pudieron cargar los foros. Intentá nuevamente más tarde.
        </p>
      )}

      {/* Buscador integrado en panel */}
      <section className="home-panel foros-toolbar" aria-label="Buscador de foros">
        <div className="foros-search">
          <span className="foros-search__icon">
            <SearchIcon />
          </span>
          <input
            className="foros-search__input"
            aria-label="Buscar foro, materia o profesor"
            placeholder="Buscar por cátedra, código, materia o docente…"
            value={query}
            onChange={e => setQuery(e.target.value)}
          />
        </div>
      </section>

      {loading ? (
        <section className="home-panel">
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={24} />
            </span>
            <h3>Cargando foros…</h3>
            <p>Estamos preparando los espacios de tus materias.</p>
          </div>
        </section>
      ) : empty ? (
        <section className="home-panel">
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={24} />
            </span>
            <h3>No hay foros disponibles</h3>
            <p>Todavía no se habilitaron foros de cátedra en el sistema.</p>
          </div>
        </section>
      ) : (
        <>
          {/* Sección: Tus cursos */}
          <section className="home-academic" aria-labelledby="mine-forums-title">
            <div className="home-section-heading">
              <div>
                <p className="home-eyebrow">Cursada actual</p>
                <h2 id="mine-forums-title">Tus cursos</h2>
              </div>
              <p className="home-section-hint">
                Acceso directo a las cátedras vinculadas con tu recorrido.
              </p>
            </div>

            {filtered.mine.length === 0 ? (
              <div className="home-panel">
                <div className="home-empty home-empty--compact">
                  <span className="home-icon-tile home-icon-tile--purple">
                    <HomeIcon name="grid" size={22} />
                  </span>
                  <h3>Sin coincidencias en tus cursos</h3>
                  <p>
                    {query
                      ? 'Probá con otro término de búsqueda.'
                      : 'No tenés cátedras asignadas actualmente.'}
                  </p>
                </div>
              </div>
            ) : (
              <div className="foros-grid">
                {filtered.mine.map(f => (
                  <Link key={f.id} to={`/foros/c/${f.id}`} className="home-academic-card">
                    <span className="home-icon-tile home-icon-tile--purple">
                      <HomeIcon name="message" />
                    </span>

                    <span className="home-academic-card__text">
                      <span className="home-eyebrow home-eyebrow--compact">
                        {f.subject.code} · {f.subject.name}
                      </span>
                      <strong>{f.name}</strong>
                      <span>
                        {f.professors.length > 0
                          ? f.professors.join(', ')
                          : 'Docentes a confirmar'}
                      </span>
                      <span className="foros-meta">
                        <span className="foros-badge foros-badge--topic">
                          {f.posts_count} {f.posts_count === 1 ? 'publicación' : 'publicaciones'}
                        </span>
                      </span>
                    </span>

                    <HomeIcon name="chevron" size={14} />
                  </Link>
                ))}
              </div>
            )}
          </section>

          {/* Sección: Otros foros */}
          <section className="home-academic" aria-labelledby="other-forums-title">
            <div className="home-section-heading">
              <div>
                <p className="home-eyebrow">Explorar oferta</p>
                <h2 id="other-forums-title">Otros foros de FIUBA</h2>
              </div>
              <p className="home-section-hint">
                Consultá material y referencias de otras cátedras y materias.
              </p>
            </div>

            {filtered.others.length === 0 ? (
              <div className="home-panel">
                <div className="home-empty home-empty--compact">
                  <span className="home-icon-tile home-icon-tile--blue">
                    <HomeIcon name="message" size={22} />
                  </span>
                  <h3>No se encontraron otros foros</h3>
                  <p>Probá ajustando el filtro de búsqueda.</p>
                </div>
              </div>
            ) : (
              <div className="foros-grid">
                {filtered.others.map(f => (
                  <Link key={f.id} to={`/foros/c/${f.id}`} className="home-academic-card">
                    <span className="home-icon-tile home-icon-tile--blue">
                      <HomeIcon name="grid" />
                    </span>

                    <span className="home-academic-card__text">
                      <span className="home-eyebrow home-eyebrow--compact">
                        {f.subject.code} · {f.subject.name}
                      </span>
                      <strong>{f.name}</strong>
                      <span>
                        {f.professors.length > 0
                          ? f.professors.join(', ')
                          : 'Docentes a confirmar'}
                      </span>
                      <span className="foros-meta">
                        <span className="foros-badge foros-badge--topic">
                          {f.posts_count} {f.posts_count === 1 ? 'publicación' : 'publicaciones'}
                        </span>
                      </span>
                    </span>

                    <HomeIcon name="chevron" size={14} />
                  </Link>
                ))}
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
}