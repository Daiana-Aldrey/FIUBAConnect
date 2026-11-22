// src/components/forum/ForumSearchResults.tsx
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { formatMaterialKind } from '../../api/library';
import { HomeIcon, ThumbsDownIcon, ThumbsUpIcon } from '../Icons';
import { MIN_SEARCH_LENGTH, hasSearchableQuery } from '../../utils/search';
import ForumRichText from './ForumRichText';

type Option = { id: number; name: string };
type SearchResult = {
  kind: 'QUESTION' | 'ANSWER' | 'MATERIAL';
  id: number;
  post_id: number;
  title: string;
  excerpt: string;
  author: { id: number; name: string };
  created_at: string;
  outdated: boolean;
  subject: { code: string; name: string };
  professorship: Option | null;
  topic: Option | null;
  material_kind: string | null;
  comments_count: number;
  likes_count: number;
  dislikes_count: number;
  in_my_courses?: boolean;
  is_followed?: boolean;
};
type SearchPage = { items: SearchResult[]; page: number; total_elements: number; total_pages: number };

const KIND_LABEL: Record<SearchResult['kind'], string> = {
  QUESTION: 'Consulta',
  ANSWER: 'Respuesta',
  MATERIAL: 'Material',
};
const SIZE = 8;
export type Sort = 'RELEVANCE' | 'NEWEST' | 'RATING';

interface Props {
  query: string;
  subjectCode: string;
  professorshipId?: string;
  topicId?: string;
  type?: string;
  sort?: Sort;
}

function formatDate(iso: string) {
  return new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: 'short', year: 'numeric' }).format(new Date(iso));
}

function resultLink(r: SearchResult) {
  return r.kind === 'ANSWER' ? `/foros/p/${r.id}` : `/foros/p/${r.post_id}`;
}

/** Consultas, respuestas y materiales del foro que contienen el texto buscado. */
export default function ForumSearchResults({ query, subjectCode, professorshipId, topicId, type, sort = 'RELEVANCE' }: Props) {
  const [results, setResults] = useState<SearchPage | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(false);
  const [page, setPage] = useState(0);

  const canSearch = hasSearchableQuery(query);

  useEffect(() => setPage(0), [query, subjectCode, professorshipId, topicId, type, sort]);

  useEffect(() => {
    if (!canSearch) {
      setResults(null);
      setLoading(false);
      setError(false);
      return;
    }
    let cancelled = false;
    const params = new URLSearchParams({ q: query, subject_code: subjectCode, page: String(page), size: String(SIZE), sort });
    if (professorshipId) params.set('professorship_id', professorshipId);
    if (topicId) params.set('topic_id', topicId);
    if (type) params.set('type', type);
    setLoading(true);
    setError(false);
    fetch(`/api/forums/search?${params}`, { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error();
        return res.json() as Promise<SearchPage>;
      })
      .then(json => {
        if (!cancelled) setResults(json);
      })
      .catch(() => {
        if (!cancelled) setError(true);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [query, subjectCode, professorshipId, topicId, type, page, sort, canSearch]);

  if (!canSearch) {
    return (
      <div className="home-empty">
        <span className="home-icon-tile home-icon-tile--green"><HomeIcon name="search" size={24} /></span>
        <h3>Escribí al menos {MIN_SEARCH_LENGTH} caracteres para buscar</h3>
        <p>Ingresá al menos {MIN_SEARCH_LENGTH} letras para ver consultas, respuestas y materiales que coincidan.</p>
      </div>
    );
  }

  if (error) {
    return (
      <p className="inline-error-message" role="alert">
        No se pudo realizar la búsqueda. Intentá nuevamente más tarde.
      </p>
    );
  }

  if (loading && !results) {
    return (
      <div className="home-empty home-empty--compact">
        <span className="home-icon-tile home-icon-tile--purple"><HomeIcon name="search" size={22} /></span>
        <h3>Buscando…</h3>
      </div>
    );
  }

  if (!results || results.items.length === 0) {
    return (
      <div className="home-empty">
        <span className="home-icon-tile home-icon-tile--green"><HomeIcon name="search" size={24} /></span>
        <h3>Sin resultados para “{query}”</h3>
        <p>Probá con otras palabras o elegí otro tema.</p>
      </div>
    );
  }

  return (
    <div aria-busy={loading}>
      <div className="foros-list">
        {results.items.map(r => (
          <Link key={`${r.kind}-${r.id}`} to={resultLink(r)} className="home-academic-card">
            <span className={`home-icon-tile home-icon-tile--${r.kind === 'MATERIAL' ? 'green' : 'blue'}`}>
              <HomeIcon name={r.kind === 'MATERIAL' ? 'bookmark' : 'message'} />
            </span>

            <span className="home-academic-card__text">
              <span className="foros-meta" style={{ marginTop: 0, marginBottom: 4 }}>
                {r.is_followed && (
                  <span className="foros-badge foros-badge--following" title="Contenido de un espacio que seguís (priorizado)">
                    Siguiendo
                  </span>
                )}
                <span className={`foros-badge foros-badge--${r.kind === 'MATERIAL' ? 'material' : 'question'}`}>
                  {KIND_LABEL[r.kind]}
                  {r.material_kind ? ` · ${formatMaterialKind(r.material_kind)}` : ''}
                </span>
                {r.topic && <span className="foros-badge foros-badge--topic">#{r.topic.name}</span>}
                {r.outdated && <span className="foros-badge">Contenido desactualizado</span>}
                <span>{r.professorship ? r.professorship.name : 'General de la materia'}</span>
              </span>

              <strong>{r.kind === 'ANSWER' ? `En respuesta a: ${r.title}` : r.title}</strong>
              {r.excerpt && (
                <span className="foros-excerpt">
                  <ForumRichText content={r.excerpt} compact />
                </span>
              )}

              <span className="foros-meta">
                <span>Por <span className="foros-author-link">{r.author.name}</span></span>
                <span>·</span>
                <time dateTime={r.created_at}>Publicado el {formatDate(r.created_at)}</time>
                {r.kind !== 'ANSWER' && r.comments_count > 0 && (
                  <>
                    <span>·</span>
                    <span className="foros-reply-count" aria-label={`${r.comments_count} ${r.comments_count === 1 ? 'respuesta' : 'respuestas'}`}>
                      <HomeIcon name="message" size={14} /> {r.comments_count}
                    </span>
                  </>
                )}
                <span>·</span>
                <span className="foros-rating" aria-label={`${r.likes_count} me gusta, ${r.dislikes_count} no me gusta`}>
                  <ThumbsUpIcon size={14} /> {r.likes_count}
                  <ThumbsDownIcon size={14} /> {r.dislikes_count}
                </span>
              </span>
            </span>

            <HomeIcon name="chevron" size={14} />
          </Link>
        ))}
      </div>

      <footer className="foros-pagination">
        <span className="foros-pagination__info">
          Página {results.page + 1} de {results.total_pages || 1} ({results.total_elements}{' '}
          {results.total_elements === 1 ? 'resultado' : 'resultados'})
        </span>
        <div className="foros-pagination__actions">
          <button type="button" className="btn btn--secondary" disabled={page === 0 || loading} onClick={() => setPage(p => p - 1)}>
            Anterior
          </button>
          <button
            type="button"
            className="btn btn--secondary"
            disabled={page + 1 >= results.total_pages || loading}
            onClick={() => setPage(p => p + 1)}
          >
            Siguiente
          </button>
        </div>
      </footer>
    </div>
  );
}
