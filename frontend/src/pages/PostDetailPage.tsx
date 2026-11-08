import { readCsrfToken } from '../api/csrf';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import VoteButtons from '../components/forum/VoteButtons';
import ReportContent, { type ReportTarget } from '../components/forum/ReportContent';
import { SUCCESS_TOAST_DURATION, useAutoDismiss } from '../hooks/useAutoDismiss';
import '../styles/home.css';
import '../styles/planificador.css';
import '../styles/foros.css';

type Author = { id: number; name: string; avatar_url?: string | null };
type Topic = { id: number; name: string };
type Subject = { code: string; name: string };
type Professorship = { id: number; name: string };

export interface PostFile {
  id: number;
  file_name: string;
  file_path: string;
  mime_type: string;
  size_bytes: number;
}

interface CommentItem {
  id: number;
  can_delete: boolean;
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
  files: PostFile[];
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

export default function PostDetailPage() {
  const { postId } = useParams();
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null);
  const [post, setPost] = useState<PostDetail | null>(null);
  const [comments, setComments] = useState<CommentItem[]>([]);
  const [activeFileId, setActiveFileId] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [newComment, setNewComment] = useState('');
  const [submittingComment, setSubmittingComment] = useState(false);
  const [success, setSuccess] = useAutoDismiss<ReportTarget | { kind: 'reply' } | null>(
    null, SUCCESS_TOAST_DURATION,
  );
  const [commentError, setCommentError] = useState('');

  useEffect(() => {
    setReportTarget(null);
    setSuccess(null);
    if (!postId) return;
    let cancelled = false;
    setLoading(true);

    fetch(`/api/forums/posts/${postId}`, { credentials: 'include' })
      .then(res => {
        if (!res.ok) throw new Error('No se pudo cargar la publicación');
        return res.json();
      })
      .then((data: PostDetail) => {
        if (cancelled) return;
        setPost(data);
        if (data.files && data.files.length > 0) {
          setActiveFileId(data.files[0].id);
        }
        if (Array.isArray(data.comments)) {
          setComments(data.comments);
        } else {
          fetch(`/api/forums/posts/${postId}/comments`, { credentials: 'include' })
            .then(r => (r.ok ? r.json() : []))
            .then(list => {
              if (!cancelled && Array.isArray(list)) setComments(list);
            });
        }
      })
      .catch(err => {
        if (!cancelled) setError(err.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => { cancelled = true; };
  }, [postId, setSuccess]);

  const handleCommentSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!post || submittingComment || !newComment.trim()) return;

    setSubmittingComment(true);
    setSuccess(null);
    setCommentError('');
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
      setSuccess({ kind: 'reply' });
    } catch {
      setCommentError('No se pudo enviar tu respuesta.');
    } finally {
      setSubmittingComment(false);
    }
  };

  if (loading) return <div className="home-page foros-page"><p className="lead">Cargando recurso…</p></div>;
  if (error || !post) return <div className="home-page foros-page"><h2>Publicación no encontrada</h2></div>;

  const activeFile = post.files?.find(f => f.id === activeFileId) || post.files?.[0];
  const activeFileUrl = activeFile ? `/api/storage/${activeFile.file_path}` : '';
  const isPdf = activeFile?.mime_type?.includes('pdf') || activeFile?.file_name?.toLowerCase().endsWith('.pdf');
  const backLink = post.professorship ? `/foros/c/${post.professorship.id}` : `/foros/m/${post.subject.code}`;

  return (
    <div className="home-page foros-page foros-reader-page">
      {reportTarget && (
        <ReportContent
          target={reportTarget}
          onClose={() => setReportTarget(null)}
          onReported={() => {
            setReportTarget(null);
            setSuccess(reportTarget);
          }}
        />
      )}
      {/* 1. BARRA SUPERIOR FIJA DEL DOCUMENTO */}
      <header className="foros-reader-topbar">
        <div className="foros-reader-topbar__left">
          <Link to={backLink} className="foros-breadcrumb">
            ← Volver a {post.subject.code}
          </Link>
          <div className="foros-reader-title-box">
            <span className="foros-reader-icon">📄</span>
            <div>
              <h1>{post.title}</h1>
              <span className="foros-reader-subtitle">
                Publicado el {formatDateTime(post.created_at)} por {post.author.name}
              </span>
              {/* Descripción ubicada debajo del título */}
              {post.body && (
                <p className="foros-reader-topbar-desc">{post.body}</p>
              )}
              {success?.kind === 'posts' && success.id === post.id && (
                <p className="inline-success-message" role="status">Reporte enviado.</p>
              )}
            </div>
          </div>
        </div>

        <div className="foros-reader-topbar__right">
          {!post.can_mark_outdated && (
            <button type="button" className="button"
              onClick={() => setReportTarget({ kind: 'posts', id: post.id })}>
              Reportar publicación
            </button>
          )}
          {activeFile && (
            <a
              href={activeFileUrl}
              download={activeFile.file_name}
              target="_blank"
              rel="noopener noreferrer"
              className="button save-plan-btn"
              style={{ textDecoration: 'none' }}
            >
              <HomeIcon name="download" size={16} />
              <span>Descargar PDF</span>
            </a>
          )}
        </div>
      </header>

      {/* Pestañas de archivos si hay múltiples adjuntos */}
      {post.files && post.files.length > 1 && (
        <div className="foros-reader-tabs-bar">
          {post.files.map(file => (
            <button
              key={file.id}
              type="button"
              className={`foros-preview-tab ${file.id === activeFile?.id ? 'foros-preview-tab--active' : ''}`}
              onClick={() => setActiveFileId(file.id)}
            >
              📄 {file.file_name}
            </button>
          ))}
        </div>
      )}

      {/* 2. ESTRUCTURA DE 2 COLUMNAS (LIENZO IZQUIERDA + SIDEBAR DERECHA) */}
      <div className="foros-reader-container">
        {/* COLUMNA IZQUIERDA: LIENZO GRIS OSCURO DEL VISOR */}
        <main className="foros-reader-canvas">
          {activeFile ? (
            isPdf ? (
              <iframe
                src={`${activeFileUrl}#toolbar=1&navpanes=0`}
                title={activeFile.file_name}
                className="foros-reader-iframe"
              />
            ) : (
              <div className="foros-image-viewer">
                <img src={activeFileUrl} alt={activeFile.file_name} />
              </div>
            )
          ) : (
            <div className="foros-fallback-viewer">
              <p>No hay vista previa disponible.</p>
            </div>
          )}
        </main>

        {/* COLUMNA DERECHA: SIDEBAR DE VALORACIÓN Y COMENTARIOS */}
        <aside className="foros-reader-sidebar">
          {/* Valoración / Votos del material */}
          <section className="foros-sidebar-section">
            <p className="eyebrow">VALORACIÓN DEL RECURSO</p>
            <h3>¿Te resultó útil?</h3>
            <div className="foros-post-vote" style={{ borderTop: 'none', paddingTop: 0, marginTop: 8 }}>
              <VoteButtons
                endpoint={`/api/forums/posts/${post.id}/rating`}
                likesCount={post.likes_count}
                dislikesCount={post.dislikes_count}
                voteByMe={post.vote_by_me}
                onChange={result => setPost(curr => curr ? { ...curr, ...result } : curr)}
              />
            </div>
          </section>

          <hr style={{ border: 'none', borderTop: '1px solid var(--app-border)', margin: '16px 0' }} />

          {/* Lista de Comentarios */}
          <section className="foros-sidebar-section">
            <div className="home-panel__header" style={{ padding: 0, marginBottom: 12 }}>
              <h3>Comentarios ({comments.length})</h3>
            </div>

            <div className="foros-comments-list">
              {comments.map(comment => (
                <div key={comment.id} className="foros-comment-card">
                  <div className="foros-comment-card__header">
                    <div className="foros-author">
                      <div className="foros-avatar" style={{ width: 32, height: 32, fontSize: '0.8rem' }}>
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
                  {!comment.can_delete && (
                    <button type="button" className="button"
                      onClick={() => setReportTarget({ kind: 'comments', id: comment.id })}>
                      Reportar comentario
                    </button>
                  )}
                  {success?.kind === 'comments' && success.id === comment.id && (
                    <p className="inline-success-message" role="status">Reporte enviado.</p>
                  )}
                </div>
              ))}
            </div>

            {/* Formulario para agregar comentario */}
            <form onSubmit={handleCommentSubmit} className="foros-form" style={{ marginTop: 16 }}>
              <label className="foros-field">
                <span className="field-label">Dejá tu comentario <span className="opcional-tag">Opcional</span></span>
                <textarea
                  className="foros-textarea"
                  rows={3}
                  placeholder="Escribí una respuesta o comentario constructivo…"
                  value={newComment}
                  onChange={e => setNewComment(e.target.value)}
                />
              </label>
              <div className="foros-form-error-slot" aria-live="polite">
                {commentError && <p className="inline-error-message" role="alert">{commentError}</p>}
                {success?.kind === 'reply' && (
                  <p className="inline-success-message" role="status">Respuesta agregada.</p>
                )}
              </div>
              <button
                type="submit"
                className="button save-plan-btn"
                disabled={submittingComment || !newComment.trim()}
                style={{ width: '100%', justifyContent: 'center' }}
              >
                {submittingComment ? 'Enviando…' : 'Responder'}
              </button>
            </form>
          </section>
        </aside>
      </div>
    </div>
  );
}