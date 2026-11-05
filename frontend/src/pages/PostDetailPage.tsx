import { readCsrfToken } from '../api/csrf';
// src/pages/PostDetailPage.tsx
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import VoteButtons from '../components/forum/VoteButtons';
import RelatedSuggestions from '../components/forum/RelatedSuggestions';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import '../styles/home.css';
import '../styles/planificador.css';
import '../styles/foros.css';

type Author = { id: number; name: string; avatar_url?: string | null };
type Topic = { id: number; name: string };
type Subject = { code: string; name: string };
type Professorship = { id: number; name: string };
type PostLink = { id: number; url: string };

interface CommentItem {
  id: number;
  author: Author;
  body: string;
  created_at: string;
  likes_count: number;
  dislikes_count: number;
  vote_by_me: 'LIKE' | 'DISLIKE' | null;
}

interface PostDetail {
  id: number;
  type: 'QUESTION' | 'MATERIAL';
  title: string;
  body: string;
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
  links: PostLink[];
  outdated: boolean;
  can_mark_outdated: boolean;
  comments?: CommentItem[];
}

function formatDateTime(iso: string) {
  const d = new Date(iso);
  return new Intl.DateTimeFormat('es-AR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(d);
}

function getInitials(name: string) {
  return name
    .split(' ')
    .filter(Boolean)
    .slice(0, 2)
    .map(part => part[0]?.toUpperCase())
    .join('');
}

function externalHref(url: string) {
  return /^https?:\/\//i.test(url) ? url : `https://${url}`;
}

export default function PostDetailPage() {
  const { postId } = useParams();
  const [post, setPost] = useState<PostDetail | null>(null);
  const [comments, setComments] = useState<CommentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [newComment, setNewComment] = useState('');
  const [submittingComment, setSubmittingComment] = useState(false);
  const [updatingOutdated, setUpdatingOutdated] = useState(false);
  const [toast, setToast] = useAutoDismiss<{ type: 'success' | 'error'; text: string } | null>(
    null,
  );

  useEffect(() => {
    if (!postId) return;
    let cancelled = false;
    setLoading(true);
    setError(null);

    fetch(`/api/forums/posts/${postId}`, { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error('No se pudo cargar la publicación');
        return res.json();
      })
      .then((data: PostDetail) => {
        if (cancelled) return;
        setPost(data);
        if (Array.isArray(data.comments)) {
          setComments(data.comments);
        } else {
          fetch(`/api/forums/posts/${postId}/comments`, { credentials: 'include' })
            .then(r => (r.ok ? r.json() : []))
            .then(list => {
              if (!cancelled && Array.isArray(list)) setComments(list);
            })
            .catch(() => undefined);
        }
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
  }, [postId]);

  // Al llegar desde la búsqueda con #respuesta-{id}, se muestra la respuesta encontrada.
  useEffect(() => {
    const hash = window.location.hash.slice(1);
    if (!hash.startsWith('respuesta-')) return;
    const target = document.getElementById(hash);
    if (!target) return;
    target.scrollIntoView({ behavior: 'smooth', block: 'center' });
    target.classList.add('foros-comment-card--highlight');
  }, [comments]);

  const handleToggleOutdated = async () => {
    if (!post || !post.can_mark_outdated || updatingOutdated) return;
    const id = post.id;
    const outdated = !post.outdated;
    setUpdatingOutdated(true);
    try {
      const token = readCsrfToken();
      const res = await fetch(`/api/forums/posts/${id}/outdated`, {
        method: 'PATCH',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
        },
        body: JSON.stringify({ outdated }),
      });
      if (!res.ok) throw new Error();
      setPost(current => current?.id === id ? { ...current, outdated } : current);
      setToast({
        type: 'success',
        text: outdated ? 'Contenido marcado como desactualizado.' : 'Marca de desactualizado retirada.',
      });
    } catch {
      setToast({ type: 'error', text: 'No se pudo actualizar la marca. Intentá nuevamente.' });
    } finally {
      setUpdatingOutdated(false);
    }
  };

  const handleCommentSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!post || submittingComment) return;

    if (newComment.trim().length < 2) {
      setToast({ type: 'error', text: 'Escribí un comentario antes de enviar.' });
      return;
    }

    setSubmittingComment(true);
    try {
      const token = readCsrfToken();
      const res = await fetch(`/api/forums/posts/${post.id}/comments`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
        },
        credentials: 'include',
        body: JSON.stringify({ body: newComment.trim() }),
      });

      if (!res.ok) throw new Error('Error al publicar el comentario');
      const created: CommentItem = await res.json();

      setComments(prev => [...prev, created]);
      setPost(prev => (prev ? { ...prev, comments_count: prev.comments_count + 1 } : prev));
      setNewComment('');
      setToast({ type: 'success', text: 'Respuesta agregada al hilo.' });
    } catch {
      setToast({
        type: 'error',
        text: 'No se pudo enviar tu respuesta. Intentá nuevamente.',
      });
    } finally {
      setSubmittingComment(false);
    }
  };

  if (loading) {
    return (
      <div className="home-page foros-page">
        <section className="home-panel">
          <div className="home-empty">
            <span className="home-icon-tile home-icon-tile--purple">
              <HomeIcon name="message" size={24} />
            </span>
            <h3>Cargando publicación…</h3>
            <p>Obteniendo el contenido y las respuestas del hilo.</p>
          </div>
        </section>
      </div>
    );
  }

  if (error || !post) {
    return (
      <div className="home-page foros-page">
        <section className="academic-picker card" role="status">
          <div className="academic-head" style={{ marginBottom: 0, alignItems: 'center' }}>
            <div>
              <p className="eyebrow">FOROS</p>
              <h2>{error || 'Publicación no encontrada'}</h2>
              <span>El hilo que buscás no existe o fue eliminado.</span>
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

  const isQuestion = post.type === 'QUESTION';
  const backLink = post.professorship
    ? `/foros/c/${post.professorship.id}`
    : `/foros/m/${post.subject.code}`;
  const backLabel = post.professorship
    ? `← Volver a ${post.professorship.name}`
    : `← Volver a ${post.subject.name}`;

  return (
    <div className="home-page foros-page">
      {/* Cabecera estilo Planificador */}
      <section className="page-title compact">
        <div>
          <Link to={backLink} className="foros-breadcrumb">
            {backLabel}
          </Link>
          <p className="eyebrow">
            {post.subject.code} · {post.subject.name}
            {post.professorship ? ` · ${post.professorship.name}` : ''}
          </p>
          <h1>{post.title}</h1>
        </div>

        <div className="action-group">
          {post.can_mark_outdated && (
            <button
              type="button"
              className="btn btn--secondary"
              onClick={handleToggleOutdated}
              disabled={updatingOutdated}
              aria-pressed={post.outdated}
            >
              {updatingOutdated
                ? 'Actualizando…'
                : post.outdated ? 'Quitar marca de desactualizado' : 'Marcar como desactualizado'}
            </button>
          )}
          <button
            type="button"
            className="action-btn-disabled"
            disabled
            title="Próximamente en Mi Biblioteca"
          >
            <HomeIcon name="bookmark" size={15} />
            <span>Guardar</span>
            <span className="soon-badge">Próximamente</span>
          </button>

        </div>
      </section>

      {toast && (
        <p className={`toast-notification toast-notification--${toast.type}`} role="alert">
          {toast.text}
        </p>
      )}

      <div className="foros-detail-layout">
      <div className="foros-detail-main">
      {/* Panel del cuerpo de la publicación */}
      <article className="home-panel" aria-label="Contenido de la publicación">
        <div className="foros-author-bar">
          <div className="foros-author">
            <div className="foros-avatar" aria-hidden="true">
              {post.author.avatar_url ? (
                <img src={post.author.avatar_url} alt={post.author.name} />
              ) : (
                getInitials(post.author.name)
              )}
            </div>
            <div className="foros-author__info">
              <span className="foros-author__name">{post.author.name}</span>
              <span className="foros-author__date">
                Publicado el {formatDateTime(post.created_at)}
              </span>
            </div>
          </div>

          <div className="foros-meta" style={{ marginTop: 0 }}>
            <span
              className={`foros-badge ${
                isQuestion ? 'foros-badge--question' : 'foros-badge--material'
              }`}
            >
              {isQuestion
                ? 'Consulta'
                : `Material${post.material_kind ? ` · ${post.material_kind}` : ''}`}
            </span>
            <span className="foros-badge foros-badge--topic">{post.topic.name}</span>
            {post.outdated && <span className="foros-badge">Contenido desactualizado</span>}
          </div>
        </div>

        <div className="foros-post-body">
          <p>{post.body || post.excerpt}</p>
          {post.links.length > 0 && (
            <div>
              <p>
                <strong>Material:</strong>
              </p>
              <ul>
                {post.links.map(link => (
                  <li key={link.id}>
                    <a href={externalHref(link.url)} target="_blank" rel="noopener noreferrer">
                      {link.url}
                    </a>
                  </li>
                ))}
              </ul>
            </div>
          )}
          <div className="foros-post-vote">
            <VoteButtons
              endpoint={`/api/forums/posts/${post.id}/rating`}
              likesCount={post.likes_count}
              dislikesCount={post.dislikes_count}
              voteByMe={post.vote_by_me}
              onChange={result => setPost(current => current ? { ...current, ...result } : current)}
            />
          </div>
        </div>
      </article>

      {/* Panel de Comentarios y Respuestas */}
      <section className="home-panel" aria-labelledby="comments-heading">
        <header className="home-panel__header">
          <div>
            <p className="home-eyebrow">Debate académico</p>
            <h2 id="comments-heading">
              Respuestas ({ Math.max(post.comments_count, comments.length) })
            </h2>
          </div>
        </header>

        {comments.length === 0 ? (
          <div className="home-empty home-empty--compact" style={{ marginBottom: 20 }}>
            <span className="home-icon-tile home-icon-tile--blue">
              <HomeIcon name="message" size={22} />
            </span>
            <h3>Todavía no hay respuestas</h3>
            <p>Sumá tu aporte o ayudá a resolver esta consulta abajo.</p>
          </div>
        ) : (
          <div className="foros-comments-list">
            {comments.map(comment => (
              <div key={comment.id} id={`respuesta-${comment.id}`} className="foros-comment-card">
                <div className="foros-comment-card__header">
                  <div className="foros-author">
                    <div
                      className="foros-avatar"
                      style={{ width: 32, height: 32, fontSize: '0.8rem' }}
                      aria-hidden="true"
                    >
                      {comment.author.avatar_url ? (
                        <img src={comment.author.avatar_url} alt={comment.author.name} />
                      ) : (
                        getInitials(comment.author.name)
                      )}
                    </div>
                    <span className="foros-author__name">{comment.author.name}</span>
                  </div>
                  <span className="foros-author__date">{formatDateTime(comment.created_at)}</span>
                </div>
                <p className="foros-comment-card__body">{comment.body}</p>
                <VoteButtons
                  endpoint={`/api/forums/comments/${comment.id}/rating`}
                  likesCount={comment.likes_count}
                  dislikesCount={comment.dislikes_count}
                  voteByMe={comment.vote_by_me}
                  onChange={result => {
                    setComments(current => current.map(item => item.id === comment.id ? { ...item, ...result } : item));
                  }}
                />
              </div>
            ))}
          </div>
        )}

        {/* Formulario para responder */}
        <form className="foros-form" onSubmit={handleCommentSubmit}>
          <label className="foros-field">
            <span className="field-label">Tu respuesta</span>
            <textarea
              className="foros-textarea"
              style={{ minHeight: 90 }}
              placeholder="Escribí una respuesta, aclaración o comentario constructivo…"
              value={newComment}
              onChange={e => setNewComment(e.target.value)}
            />
          </label>
          <div className="foros-form-actions">
            <button
              type="submit"
              className="button save-plan-btn"
              disabled={submittingComment || !newComment.trim()}
            >
              <HomeIcon name="message" size={16} />
              {submittingComment ? 'Enviando…' : 'Responder en el hilo'}
            </button>
          </div>
        </form>
      </section>
      </div>

      {isQuestion && (
        <RelatedSuggestions postId={post.id} professorshipId={post.professorship?.id ?? null} />
      )}
      </div>
    </div>
  );
}