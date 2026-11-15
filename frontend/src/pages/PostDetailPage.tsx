import { readCsrfToken } from '../api/csrf';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import RatingButtons from '../components/forum/RatingButtons';
import ReportContent, { type ReportTarget } from '../components/forum/ReportContent';
import CommentMenu from '../components/forum/CommentMenu';
import CommentEditor from '../components/forum/CommentEditor';
import ShareCommentDialog from '../components/forum/ShareCommentDialog';
import { copyToClipboard } from '../components/forum/forumLinks';
import RelatedSuggestions from '../components/forum/RelatedSuggestions';
import SaveToLibraryButton from '../components/library/SaveToLibraryButton';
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

interface PostLink {
  id: number;
  url: string;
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
  const [shareComment, setShareComment] = useState<CommentItem | null>(null);
  const [editingCommentId, setEditingCommentId] = useState<number | null>(null);
  const [highlightedCommentId, setHighlightedCommentId] = useState<number | null>(null);
  const [commentsLoaded, setCommentsLoaded] = useState(false);
  const [shared, setShared] = useAutoDismiss<{ commentId: number; count: number } | null>(null, 3000);
  const [copied, setCopied] = useAutoDismiss<{ commentId: number; message: string } | null>(null, 2000);
  const { hash } = useLocation();

  useEffect(() => {
    setReportTarget(null);
    setSuccess(null);
    if (!postId) return;
    let cancelled = false;
    setLoading(true);
    setCommentsLoaded(false);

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
          setCommentsLoaded(true);
        } else {
          fetch(`/api/forums/posts/${postId}/comments`, { credentials: 'include' })
            .then(r => (r.ok ? r.json() : []))
            .then(list => {
              if (!cancelled && Array.isArray(list)) setComments(list);
            })
            .finally(() => { if (!cancelled) setCommentsLoaded(true); });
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

  const sharedCommentMatch = hash.match(/^#comentario-(\d+)$/);
  const sharedCommentId = sharedCommentMatch ? Number(sharedCommentMatch[1]) : null;
  const sharedCommentMissing = commentsLoaded && sharedCommentId !== null
    && !comments.some(c => c.id === sharedCommentId);

  useEffect(() => {
    if (sharedCommentId === null) return;
    const card = document.getElementById(`comentario-${sharedCommentId}`);
    if (!card) return;
    card.scrollIntoView({ behavior: 'smooth', block: 'center' });
    setHighlightedCommentId(sharedCommentId);
    const timer = window.setTimeout(() => setHighlightedCommentId(null), 2500);
    return () => window.clearTimeout(timer);
  }, [sharedCommentId, commentsLoaded]);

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

  const toggleOutdated = async () => {
    if (!post) return;
    try {
      const token = readCsrfToken();
      const res = await fetch(`/api/forums/posts/${post.id}/outdated`, {
        method: 'PATCH',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
        },
        body: JSON.stringify({ outdated: !post.outdated }),
      });
      if (!res.ok) throw new Error('No se pudo actualizar la marca');
      setPost(prev => prev ? { ...prev, outdated: !prev.outdated } : prev);
    } catch {
      // Error silencioso; se podría mostrar un toast si se desea
    }
  };

  const deleteComment = async (commentId: number) => {
    if (!post) return;
    try {
      const token = readCsrfToken();
      const res = await fetch(`/api/forums/posts/${post.id}/comments/${commentId}`, {
        method: 'DELETE',
        credentials: 'include',
        headers: {
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
        },
      });
      if (!res.ok) throw new Error('No se pudo eliminar el comentario');
      setComments(prev => prev.filter(c => c.id !== commentId));
      setPost(prev => prev ? { ...prev, comments_count: Math.max(0, prev.comments_count - 1) } : prev);
    } catch {
      // Error silencioso
    }
  };

  const updateComment = async (commentId: number, body: string) => {
    if (!post) return;
    const token = readCsrfToken();
    const res = await fetch(`/api/forums/posts/${post.id}/comments/${commentId}`, {
      method: 'PUT',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { 'X-XSRF-TOKEN': token } : {}),
      },
      body: JSON.stringify({ body }),
    });
    if (!res.ok) throw new Error('No se pudo editar el comentario');
    const updated: { body: string } = await res.json();
    setComments(prev => prev.map(c => c.id === commentId ? { ...c, body: updated.body } : c));
    setEditingCommentId(null);
  };

  if (loading) return <div className="home-page foros-page"><p className="lead">Cargando recurso…</p></div>;
  if (error || !post) return <div className="home-page foros-page"><h2>Publicación no encontrada</h2></div>;

  const hasFiles = Boolean(post.files && post.files.length > 0);
  const activeFile = hasFiles ? (post.files?.find(f => f.id === activeFileId) || post.files?.[0]) : null;
  const activeFileUrl = activeFile ? `/api/storage/${activeFile.file_path}` : '';
  const isPdf = activeFile?.mime_type?.includes('pdf') || activeFile?.file_name?.toLowerCase().endsWith('.pdf');
  const isImage = activeFile?.mime_type?.startsWith('image/') || /\.(png|jpe?g|webp|gif)$/i.test(activeFile?.file_name || '');
  const backLink = post.professorship ? `/foros/c/${post.professorship.id}` : `/foros/m/${post.subject.code}`;

  const reportDialog = reportTarget && (
    <ReportContent
      target={reportTarget}
      onClose={() => setReportTarget(null)}
      onReported={() => {
        setReportTarget(null);
        setSuccess(reportTarget);
      }}
    />
  );
  const reportPostButton = !post.can_mark_outdated && (
    <button type="button" className="button"
      onClick={() => setReportTarget({ kind: 'posts', id: post.id })}>
      Reportar publicación
    </button>
  );
  const reportPostStatus = success?.kind === 'posts' && success.id === post.id && (
    <p className="inline-success-message" role="status">Reporte enviado.</p>
  );

  const shareDialog = shareComment && (
    <ShareCommentDialog
      postId={post.id}
      postTitle={post.title}
      comment={shareComment}
      onClose={() => setShareComment(null)}
      onShared={count => {
        setShared({ commentId: shareComment.id, count });
        setShareComment(null);
      }}
    />
  );

  function copyComment(commentId: number, text: string) {
    copyToClipboard(text)
      .then(() => setCopied({ commentId, message: 'Texto copiado.' }))
      .catch(() => setCopied({ commentId, message: 'No se pudo copiar.' }));
  }

  function renderCommentAction(comment: CommentItem) {
    return (
      <CommentMenu
        mine={comment.can_delete}
        onShare={() => setShareComment(comment)}
        onCopyText={() => copyComment(comment.id, comment.body)}
        onReport={() => setReportTarget({ kind: 'comments', id: comment.id })}
        onEdit={() => setEditingCommentId(comment.id)}
        onDelete={() => deleteComment(comment.id)}
      />
    );
  }

  function renderCommentBody(comment: CommentItem) {
    return editingCommentId === comment.id ? (
      <CommentEditor
        initialBody={comment.body}
        onCancel={() => setEditingCommentId(null)}
        onSave={body => updateComment(comment.id, body)}
      />
    ) : (
      <p className="foros-comment-card__body">{comment.body}</p>
    );
  }

  function renderCommentStatus(comment: CommentItem) {
    if (success?.kind === 'comments' && success.id === comment.id) {
      return <p className="inline-success-message" role="status">Reporte enviado.</p>;
    }
    if (copied?.commentId === comment.id) {
      return <p className="inline-success-message" role="status">{copied.message}</p>;
    }
    if (shared?.commentId === comment.id) {
      return (
        <p className="inline-success-message" role="status">
          Compartido por chat con {shared.count} {shared.count === 1 ? 'conexión' : 'conexiones'}.
        </p>
      );
    }
    return null;
  }

  function commentCardProps(comment: CommentItem) {
    return {
      id: `comentario-${comment.id}`,
      className: `foros-comment-card${highlightedCommentId === comment.id ? ' foros-comment-card--highlight' : ''}`,
    };
  }


  // Si la consulta/publicación NO adjuntó archivo ni imagen, se muestra verticalmente
  // con la consulta arriba y las respuestas abajo (sin espacio de iframe vacío al lado).
  if (!hasFiles) {
    return (
      <div className="home-page foros-page">
        {reportDialog}
        {shareDialog}

        <div className="foros-thread-container">
          <Link to={backLink} className="foros-breadcrumb" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <HomeIcon name="arrow-left" size={14} /> Volver a {post.subject.code}
          </Link>

          {/* Tarjeta Principal de la Consulta / Publicación */}
          <article className="foros-thread-card">
            <header className="foros-thread-header">
              <div className="foros-meta">
                <span className={`foros-badge foros-badge--${post.type === 'MATERIAL' ? 'material' : 'question'}`}>
                  {post.type === 'MATERIAL' ? 'Material de estudio' : 'Consulta'}
                  {post.material_kind ? ` · ${post.material_kind}` : ''}
                </span>
                {post.topic && <span className="foros-badge foros-badge--topic">#{post.topic.name}</span>}
                {post.professorship ? (
                  <span>{post.professorship.name}</span>
                ) : (
                  <span>General de la materia</span>
                )}
              </div>

              <h1 className="foros-thread-title">{post.title}</h1>

              <div className="foros-author" style={{ marginTop: 4 }}>
                <div className="foros-avatar">
                  {post.author.avatar_url ? (
                    <img src={post.author.avatar_url} alt={post.author.name} />
                  ) : (
                    getInitials(post.author.name)
                  )}
                </div>
                <div className="foros-author__info">
                  <span className="foros-author__name">{post.author.name}</span>
                  <span className="foros-author__date">Publicado el {formatDateTime(post.created_at)}</span>
                </div>
              </div>
            </header>

            <div className="foros-thread-body">
              <p>{post.body}</p>
              {reportPostStatus}
            </div>

            {post.links && post.links.length > 0 && (
              <div className="foros-attachments">
                <h4>Links adjuntos</h4>
                <div className="foros-files-grid">
                  {post.links.map(link => (
                    <div key={link.id} className="foros-file-card">
                      <div className="foros-file-info">
                        <span className="foros-file-icon">🔗</span>
                        <div className="foros-file-details">
                          <a
                            href={link.url}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="foros-file-name"
                          >
                            {link.url}
                          </a>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}

            <footer className="foros-thread-actions">
              {reportPostButton}
              <SaveToLibraryButton postId={post.id} />
              {post.can_mark_outdated && (
                <button
                  type="button"
                  className="button"
                  onClick={toggleOutdated}
                >
                  {post.outdated ? 'Marcar como vigente' : 'Marcar como desactualizado'}
                </button>
              )}
              <span className="foros-thread-actions-label">
                {post.type === 'QUESTION' ? '¿Te resultó útil esta consulta?' : '¿Te resultó útil este recurso?'}
              </span>
              <RatingButtons
                contentType={post.type === 'MATERIAL' ? 'POST_MATERIAL' : 'POST_QUESTION'}
                contentId={post.id}
                initialSummary={{
                  likes: post.likes_count,
                  dislikes: post.dislikes_count,
                  total: post.likes_count + post.dislikes_count,
                  noRatings: post.likes_count + post.dislikes_count === 0,
                }}
                initialVoteByMe={post.vote_by_me}
                onChange={(summary, voteByMe) => setPost(curr => curr ? { ...curr, likes_count: summary.likes, dislikes_count: summary.dislikes, vote_by_me: voteByMe } : curr)}
              />
            </footer>
          </article>

          {/* Sección de Respuestas DEBAJO de la consulta */}
          <section className="foros-thread-replies">
            <div className="foros-thread-replies-header">
              <h2>{post.type === 'QUESTION' ? `Respuestas (${comments.length})` : `Comentarios (${comments.length})`}</h2>
            </div>

            {sharedCommentMissing && (
              <p className="foros-shared-missing" role="status">
                El comentario que te compartieron ya no está disponible. Puede que su autor lo haya eliminado.
              </p>
            )}
            <div className="foros-comments-list">
              {comments.length === 0 ? (
                <div
                  className="home-empty home-empty--compact"
                  style={{
                    padding: '32px 16px',
                    background: 'var(--app-surface)',
                    border: '1px solid var(--app-border)',
                    borderRadius: '12px',
                  }}
                >
                  <p style={{ margin: 0, color: 'var(--color-muted)' }}>
                    {post.type === 'QUESTION'
                      ? 'Todavía no hay respuestas. ¡Sé la primera persona en responder y ayudar!'
                      : 'Todavía no hay comentarios. ¡Sé la primera persona en comentar!'}
                  </p>
                </div>
              ) : (
                comments.map(comment => (
                  <div key={comment.id} {...commentCardProps(comment)}>
                    <div className="foros-comment-card__header">
                      <div className="foros-author">
                        <div className="foros-avatar" style={{ width: 34, height: 34, fontSize: '0.825rem' }}>
                          {comment.author.avatar_url ? (
                            <img src={comment.author.avatar_url} alt={comment.author.name} />
                          ) : (
                            getInitials(comment.author.name)
                          )}
                        </div>
                        <div className="foros-author__info">
                          <span className="foros-author__name">{comment.author.name}</span>
                          <span className="foros-author__date">{formatDateTime(comment.created_at)}</span>
                        </div>
                      </div>
                      {renderCommentAction(comment)}
                    </div>
                    {renderCommentBody(comment)}
                    <RatingButtons
                      contentType="COMMENT"
                      contentId={comment.id}
                      initialSummary={{
                        likes: comment.likes_count,
                        dislikes: comment.dislikes_count,
                        total: comment.likes_count + comment.dislikes_count,
                        noRatings: comment.likes_count + comment.dislikes_count === 0,
                      }}
                      initialVoteByMe={comment.vote_by_me}
                    />
                    {renderCommentStatus(comment)}
                  </div>
                ))
              )}
            </div>

            {/* Formulario para agregar respuesta */}
            <div className="foros-thread-reply-form">
              <h3 style={{ margin: '0 0 12px 0', fontSize: '1.1rem', fontWeight: 700 }}>
                {post.type === 'QUESTION' ? 'Dejá tu respuesta' : 'Dejá tu comentario'}
              </h3>
              <form onSubmit={handleCommentSubmit} className="foros-form">
                <label className="foros-field">
                  <textarea
                    className="foros-textarea"
                    rows={4}
                    placeholder={
                      post.type === 'QUESTION'
                        ? 'Escribí una respuesta clara para ayudar con esta consulta…'
                        : 'Escribí un comentario constructivo…'
                    }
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
                <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 12 }}>
                  <button
                    type="submit"
                    className="button save-plan-btn"
                    disabled={submittingComment || !newComment.trim()}
                  >
                    {submittingComment ? 'Enviando…' : 'Publicar respuesta'}
                  </button>
                </div>
              </form>
            </div>
          </section>

          <RelatedSuggestions
            postId={post.id}
            professorshipId={post.professorship?.id ?? null}
          />
        </div>
      </div>
    );
  }

  return (
    <div className="home-page foros-page foros-reader-page">
      {reportDialog}
        {shareDialog}
      {/* 1. BARRA SUPERIOR FIJA DEL DOCUMENTO O IMAGEN */}
      <header className="foros-reader-topbar">
        <div className="foros-reader-topbar__left">
          <Link to={backLink} className="foros-breadcrumb" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <HomeIcon name="arrow-left" size={14} /> Volver a {post.subject.code}
          </Link>
          <div className="foros-reader-title-box">
            <span
              className={`foros-reader-icon foros-reader-icon--${post.type === 'QUESTION' ? 'blue' : 'green'}`}
              aria-hidden="true"
            >
              <HomeIcon name={post.type === 'QUESTION' ? 'message' : 'file'} size={22} />
            </span>
            <div>
              <h1>{post.title}</h1>
              <span className="foros-reader-subtitle">
                Publicado el {formatDateTime(post.created_at)} por <Link to={`/perfil/${post.author.id}`} className="foros-author-link">{post.author.name}</Link>
              </span>
              {/* Descripción ubicada debajo del título */}
              {post.body && (
                <p className="foros-reader-topbar-desc">{post.body}</p>
              )}
              {post.links && post.links.length > 0 && (
                <div className="foros-attachments" style={{ marginTop: 12 }}>
                  <h4 style={{ margin: '0 0 8px 0', fontSize: '0.9rem', fontWeight: 600 }}>Links adjuntos</h4>
                  <div className="foros-files-grid">
                    {post.links.map(link => (
                      <div key={link.id} className="foros-file-card">
                        <div className="foros-file-info">
                          <span className="foros-file-icon">🔗</span>
                          <div className="foros-file-details">
                            <a
                              href={link.url}
                              target="_blank"
                              rel="noopener noreferrer"
                              className="foros-file-name"
                            >
                              {link.url}
                            </a>
                          </div>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              )}
              {reportPostStatus}
            </div>
          </div>
        </div>

        <div className="foros-reader-topbar__right">
          {reportPostButton}
          <SaveToLibraryButton postId={post.id} />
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
              <span>{isPdf ? 'Descargar PDF' : isImage ? 'Descargar imagen' : 'Descargar archivo'}</span>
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
              <HomeIcon name="file" size={16} />
              <span>{file.file_name}</span>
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
          {/* Valoración / Votos del material o consulta */}
          <section className="foros-sidebar-section">
            <p className="eyebrow">{post.type === 'QUESTION' ? 'VALORACIÓN DE LA CONSULTA' : 'VALORACIÓN DEL RECURSO'}</p>
            <h3>¿Te resultó útil?</h3>
            <div className="foros-post-vote" style={{ borderTop: 'none', paddingTop: 0, marginTop: 8 }}>
              <RatingButtons
                contentType={post.type === 'MATERIAL' ? 'POST_MATERIAL' : 'POST_QUESTION'}
                contentId={post.id}
                initialSummary={{
                  likes: post.likes_count,
                  dislikes: post.dislikes_count,
                  total: post.likes_count + post.dislikes_count,
                  noRatings: post.likes_count + post.dislikes_count === 0,
                }}
                initialVoteByMe={post.vote_by_me}
                onChange={(summary, voteByMe) => setPost(curr => curr ? { ...curr, likes_count: summary.likes, dislikes_count: summary.dislikes, vote_by_me: voteByMe } : curr)}
              />
            </div>
          </section>

          <hr style={{ border: 'none', borderTop: '1px solid var(--app-border)', margin: '16px 0' }} />

          {/* Lista de Comentarios / Respuestas */}
          <section className="foros-sidebar-section">
            <div className="home-panel__header" style={{ padding: 0, marginBottom: 12 }}>
              <h3>{post.type === 'QUESTION' ? `Respuestas (${comments.length})` : `Comentarios (${comments.length})`}</h3>
            </div>

            {sharedCommentMissing && (
              <p className="foros-shared-missing" role="status">
                El comentario que te compartieron ya no está disponible. Puede que su autor lo haya eliminado.
              </p>
            )}
            <div className="foros-comments-list">
              {comments.map(comment => (
                <div key={comment.id} {...commentCardProps(comment)}>
                  <div className="foros-comment-card__header">
                    <div className="foros-author">
                      <div className="foros-avatar" style={{ width: 32, height: 32, fontSize: '0.8rem' }}>
                        {comment.author.avatar_url ? (
                          <img src={comment.author.avatar_url} alt={comment.author.name} />
                        ) : (
                          getInitials(comment.author.name)
                        )}
                      </div>
                      <Link to={`/perfil/${comment.author.id}`} className="foros-author__name">{comment.author.name}</Link>
                    </div>
                    <div className="foros-comment-card__meta">
                      <span className="foros-author__date">{formatDateTime(comment.created_at)}</span>
                      {renderCommentAction(comment)}
                    </div>
                  </div>
                  {renderCommentBody(comment)}
                  <RatingButtons
                    contentType="COMMENT"
                    contentId={comment.id}
                    initialSummary={{
                      likes: comment.likes_count,
                      dislikes: comment.dislikes_count,
                      total: comment.likes_count + comment.dislikes_count,
                      noRatings: comment.likes_count + comment.dislikes_count === 0,
                    }}
                    initialVoteByMe={comment.vote_by_me}
                  />
                  {renderCommentStatus(comment)}
                </div>
              ))}
            </div>

            {/* Formulario para agregar comentario */}
            <form onSubmit={handleCommentSubmit} className="foros-form" style={{ marginTop: 16 }}>
              <label className="foros-field">
                <span className="field-label">
                  {post.type === 'QUESTION' ? 'Dejá tu respuesta' : 'Dejá tu comentario'} {!newComment.trim() && <span className="opcional-tag">Opcional</span>}
                </span>
                <textarea
                  className="foros-textarea"
                  rows={3}
                  placeholder={
                    post.type === 'QUESTION'
                      ? 'Escribí una respuesta constructiva para ayudar…'
                      : 'Escribí una respuesta o comentario constructivo…'
                  }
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

          <RelatedSuggestions
            postId={post.id}
            professorshipId={post.professorship?.id ?? null}
          />
        </aside>
      </div>
    </div>
  );
}