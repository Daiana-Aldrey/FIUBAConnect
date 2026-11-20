import PageHeading from '../components/PageHeading';
import UserAvatar from '../components/UserAvatar';
import { http } from '../api/http';
import { formatMaterialKind } from '../api/library';
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import RatingButtons from '../components/forum/RatingButtons';
import ReportContent, { type ReportTarget } from '../components/forum/ReportContent';
import CommentMenu from '../components/forum/CommentMenu';
import CommentEditor from '../components/forum/CommentEditor';
import ForumRichEditor from '../components/forum/ForumRichEditor';
import ForumRichText from '../components/forum/ForumRichText';
import ShareCommentDialog from '../components/forum/ShareCommentDialog';
import { copyToClipboard } from '../components/forum/forumLinks';
import RelatedSuggestions from '../components/forum/RelatedSuggestions';
import SaveToLibraryButton from '../components/library/SaveToLibraryButton';
import { ratingContentType, type PostTag } from '../components/forum/types';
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
  type: 'QUESTION' | 'MATERIAL' | null;
  title: string;
  body: string;
  excerpt: string;
  author: Author;
  created_at: string;
  subject: Subject;
  professorship: Professorship | null;
  topic: Topic | null;
  tags: PostTag[];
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

const COMMENTS_PAGE_SIZE = 10;

function formatDateTime(iso: string) {
  const d = new Date(iso);
  return new Intl.DateTimeFormat('es-AR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  }).format(d);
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
  const [commentPage, setCommentPage] = useState(0);
  const [zoomImageOpen, setZoomImageOpen] = useState(false);
  const zoomDialogRef = useRef<HTMLDialogElement | null>(null);
  const repliesTopRef = useRef<HTMLElement | null>(null);
  const [shared, setShared] = useAutoDismiss<{ commentId: number; count: number } | null>(null, 3000);
  const [copied, setCopied] = useAutoDismiss<{ commentId: number; message: string } | null>(null, 2000);
  const { hash } = useLocation();

  useEffect(() => {
    setReportTarget(null);
    setSuccess(null);
    setCommentPage(0);
    setZoomImageOpen(false);
    if (!postId) return;
    let cancelled = false;
    setLoading(true);
    setCommentsLoaded(false);

    http.get<PostDetail>(`/api/forums/posts/${postId}`, { fallbackError: 'No se pudo cargar la publicación' })
      .then(data => {
        if (cancelled) return;
        setPost(data);
        if (data.files && data.files.length > 0) {
          setActiveFileId(data.files[0].id);
        }
        http.get<CommentItem[]>(`/api/forums/posts/${postId}/comments`)
          .then(list => {
            if (!cancelled) setComments(list);
          })
          .catch(() => undefined)
          .finally(() => { if (!cancelled) setCommentsLoaded(true); });
      })
      .catch(err => {
        if (!cancelled) setError(err.message);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => { cancelled = true; };
  }, [postId, setSuccess]);

  // Comentario compartido por chat: /foros/p/:id#comentario-:commentId
  const sharedCommentMatch = hash.match(/^#comentario-(\d+)$/);
  const sharedCommentId = sharedCommentMatch ? Number(sharedCommentMatch[1]) : null;
  const sharedCommentMissing = commentsLoaded && sharedCommentId !== null
    && !comments.some(c => c.id === sharedCommentId);

  useEffect(() => {
    if (sharedCommentId === null || !commentsLoaded) return;
    const idx = comments.findIndex(c => c.id === sharedCommentId);
    if (idx === -1) return;
    const targetPage = Math.floor(idx / COMMENTS_PAGE_SIZE);
    if (commentPage !== targetPage) {
      setCommentPage(targetPage);
      return;
    }
    const card = document.getElementById(`comentario-${sharedCommentId}`);
    if (!card) return;
    card.scrollIntoView({ behavior: 'smooth', block: 'center' });
    setHighlightedCommentId(sharedCommentId);
    const timer = window.setTimeout(() => setHighlightedCommentId(null), 2500);
    return () => window.clearTimeout(timer);
  }, [sharedCommentId, commentsLoaded, comments, commentPage]);

  useEffect(() => {
    const dialog = zoomDialogRef.current;
    if (!dialog) return;
    if (zoomImageOpen && !dialog.open) {
      dialog.showModal();
    } else if (!zoomImageOpen && dialog.open) {
      dialog.close();
    }
  }, [zoomImageOpen]);

  const handleCommentSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!post || submittingComment || !newComment.trim()) return;

    setSubmittingComment(true);
    setSuccess(null);
    setCommentError('');
    try {
      const created = await http.post<CommentItem>(`/api/forums/posts/${post.id}/comments`, { body: newComment.trim() });

      setComments(prev => [created, ...prev]);
      setCommentPage(0);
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
      await http.patch(`/api/forums/posts/${post.id}/outdated`, { outdated: !post.outdated });
      setPost(prev => prev ? { ...prev, outdated: !prev.outdated } : prev);
    } catch {
      // Error silencioso; se podría mostrar un toast si se desea
    }
  };

  const deleteComment = async (commentId: number) => {
    if (!post) return;
    try {
      await http.delete(`/api/forums/posts/${post.id}/comments/${commentId}`);
      setComments(prev => prev.filter(c => c.id !== commentId));
      setPost(prev => prev ? { ...prev, comments_count: Math.max(0, prev.comments_count - 1) } : prev);
    } catch {
      // Error silencioso
    }
  };

  const updateComment = async (commentId: number, body: string) => {
    if (!post) return;
    const updated = await http.put<{ body: string }>(`/api/forums/posts/${post.id}/comments/${commentId}`, { body });
    setComments(prev => prev.map(c => (c.id === commentId ? { ...c, body: updated.body } : c)));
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

  const tagList = (post.tags?.length ?? 0) > 0 && (
    <div className="foros-post-tags">
      {post.tags.map(tag => (
        <Link key={tag.slug} to={`/foros/m/${post.subject.code}?tag=${tag.slug}`} className="foros-tag">
          #{tag.name}
        </Link>
      ))}
    </div>
  );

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
  const successToastMessage =
    success?.kind === 'reply'
      ? 'Respuesta agregada.'
      : success?.kind === 'posts' || success?.kind === 'comments'
        ? 'Reporte enviado.'
        : copied?.message === 'Texto copiado.'
          ? copied.message
          : shared
            ? `Compartido por chat con ${shared.count} ${shared.count === 1 ? 'conexión' : 'conexiones'}.`
            : null;

  const successToast = successToastMessage && (
    <div className="toast-notification toast-notification--success" role="status">
      {successToastMessage}
    </div>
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
      <div className="foros-comment-card__body">
        <ForumRichText content={comment.body} />
      </div>
    );
  }

  function renderCommentStatus(comment: CommentItem) {
    if (copied?.commentId === comment.id && copied.message !== 'Texto copiado.') {
      return <p className="inline-error-message" role="alert">{copied.message}</p>;
    }
    return null;
  }

  function commentCardProps(comment: CommentItem) {
    return {
      id: `comentario-${comment.id}`,
      className: `foros-comment-card${highlightedCommentId === comment.id ? ' foros-comment-card--highlight' : ''}`,
    };
  }

  const sharedMissingNotice = sharedCommentMissing && (
    <p className="foros-shared-missing" role="status">
      El comentario que te compartieron ya no está disponible. Puede que su autor lo haya eliminado.
    </p>
  );

  const totalCommentPages = Math.max(1, Math.ceil(comments.length / COMMENTS_PAGE_SIZE));
  const safeCommentPage = Math.min(commentPage, totalCommentPages - 1);
  const commentStart = safeCommentPage * COMMENTS_PAGE_SIZE;
  const visibleComments = comments.slice(commentStart, commentStart + COMMENTS_PAGE_SIZE);
  const remainingComments = Math.max(0, comments.length - (commentStart + visibleComments.length));

  const changeCommentPage = (nextPage: number) => {
    setCommentPage(nextPage);
    window.requestAnimationFrame(() => {
      repliesTopRef.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    });
  };

  const renderCommentsPager = () => comments.length > COMMENTS_PAGE_SIZE && (
    <div className="foros-comments-pager" aria-label="Paginación de respuestas">
      <span className="foros-comments-pager__info">
        Mostrando {commentStart + 1}–{commentStart + visibleComments.length} de {comments.length} (por relevancia)
      </span>
      <div className="foros-comments-pager__actions">
        {safeCommentPage > 1 && (
          <button type="button" className="foros-comments-pager__btn" onClick={() => changeCommentPage(0)}>
            Top 10
          </button>
        )}
        {safeCommentPage > 0 && (
          <button type="button" className="foros-comments-pager__btn" onClick={() => changeCommentPage(safeCommentPage - 1)}>
            ← Anteriores
          </button>
        )}
        {remainingComments > 0 && (
          <button type="button" className="foros-comments-pager__btn" onClick={() => changeCommentPage(safeCommentPage + 1)}>
            Ver más ({remainingComments}) →
          </button>
        )}
      </div>
    </div>
  );

  // Si la consulta/publicación NO adjuntó archivo ni imagen, se muestra verticalmente
  // con la consulta arriba y las respuestas abajo (sin espacio de iframe vacío al lado).
  if (!hasFiles) {
    return (
      <div className="home-page foros-page">
        {successToast}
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
                  {post.material_kind ? ` · ${formatMaterialKind(post.material_kind)}` : ''}
                </span>
                {post.topic && <span className="foros-badge foros-badge--topic">#{post.topic.name}</span>}
                {post.professorship ? (
                  <span>{post.professorship.name}</span>
                ) : (
                  <span>General de la materia</span>
                )}
              </div>

              <PageHeading title={post.title} />
              {tagList}

              <div className="foros-author" style={{ marginTop: 4 }}>
                <UserAvatar
                  className="foros-avatar"
                  name={post.author.name}
                  avatarUrl={post.author.avatar_url}
                  alt={post.author.name}
                  ariaHidden={false}
                />
                <div className="foros-author__info">
                  <span className="foros-author__name">{post.author.name}</span>
                  <span className="foros-author__date">Publicado el {formatDateTime(post.created_at)}</span>
                </div>
              </div>
            </header>

            <div className="foros-thread-body">
              <ForumRichText content={post.body} />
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
              <div className="foros-thread-actions__group">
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
              </div>
              <div className="foros-thread-actions__rating">
                <RatingButtons
                  contentType={ratingContentType(post.type)}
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
            </footer>
          </article>

          {/* Sección de Respuestas DEBAJO de la consulta */}
          <section className="foros-thread-replies" ref={repliesTopRef}>
            <div className="foros-thread-replies-header">
              <h2>{post.type !== 'MATERIAL' ? `Respuestas (${comments.length})` : `Comentarios (${comments.length})`}</h2>
            </div>

            {sharedMissingNotice}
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
                    {post.type !== 'MATERIAL'
                      ? 'Todavía no hay respuestas. ¡Sé la primera persona en responder y ayudar!'
                      : 'Todavía no hay comentarios. ¡Sé la primera persona en comentar!'}
                  </p>
                </div>
              ) : (
                visibleComments.map(comment => (
                  <div key={comment.id} {...commentCardProps(comment)}>
                    <div className="foros-comment-card__header">
                      <div className="foros-author">
                        <UserAvatar
                          className="foros-avatar"
                          style={{ width: 34, height: 34, fontSize: '0.825rem' }}
                          name={comment.author.name}
                          avatarUrl={comment.author.avatar_url}
                          alt={comment.author.name}
                          ariaHidden={false}
                        />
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
            {renderCommentsPager()}

            {/* Formulario para agregar respuesta */}
            <div className="foros-thread-reply-form">
              <h3 style={{ margin: '0 0 12px 0', fontSize: '1.1rem', fontWeight: 700 }}>
                {post.type !== 'MATERIAL' ? 'Dejá tu respuesta' : 'Dejá tu comentario'}
              </h3>
              <form onSubmit={handleCommentSubmit} className="foros-form">
                <div className="foros-field">
                  <ForumRichEditor
                    rows={4}
                    maxLength={4000}
                    ariaLabel={post.type !== 'MATERIAL' ? 'Dejá tu respuesta' : 'Dejá tu comentario'}
                    placeholder={
                      post.type !== 'MATERIAL'
                        ? 'Escribí una respuesta clara para ayudar con esta consulta…'
                        : 'Escribí un comentario constructivo…'
                    }
                    value={newComment}
                    onChange={setNewComment}
                  />
                  <small className="foros-reply-counter">
                    {newComment.length}/4000 caracteres
                    <strong role="status">{newComment.length === 4000 ? ' · Llegaste al límite.' : ''}</strong>
                  </small>
                </div>
                <div className="foros-form-error-slot" aria-live="polite">
                  {commentError && <p className="inline-error-message" role="alert">{commentError}</p>}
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
      {successToast}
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
              className={`foros-reader-icon foros-reader-icon--${post.type !== 'MATERIAL' ? 'blue' : 'green'}`}
              aria-hidden="true"
            >
              <HomeIcon name={post.type !== 'MATERIAL' ? 'message' : 'file'} size={22} />
            </span>
            <div>
              <PageHeading title={post.title} />
              {tagList}
              <span className="foros-reader-subtitle">
                Publicado el {formatDateTime(post.created_at)} por <Link to={`/perfil/${post.author.id}`} className="foros-author-link">{post.author.name}</Link>
              </span>
              {/* Descripción ubicada debajo del título */}
              {post.body && (
                <div className="foros-reader-topbar-desc">
                  <ForumRichText content={post.body} />
                </div>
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
      <div className={`foros-reader-container${!isPdf ? ' foros-reader-container--media' : ''}`}>
        {/* COLUMNA IZQUIERDA: VISOR DE DOCUMENTO O IMAGEN */}
        <main className={`foros-reader-canvas${isImage ? ' foros-reader-canvas--image' : !isPdf ? ' foros-reader-canvas--fallback' : ''}`}>
          {activeFile ? (
            isPdf ? (
              <iframe
                src={`${activeFileUrl}#toolbar=1&navpanes=0`}
                title={activeFile.file_name}
                className="foros-reader-iframe"
              />
            ) : isImage ? (
              <>
                <div className="foros-image-viewer">
                  <button
                    type="button"
                    className="foros-image-viewer__trigger"
                    onClick={() => setZoomImageOpen(true)}
                    title="Ampliar imagen"
                    aria-label={`Ampliar imagen ${activeFile.file_name}`}
                  >
                    <img src={activeFileUrl} alt={activeFile.file_name} />
                  </button>
                </div>
                <div className="foros-image-viewer__bar">
                  <span className="foros-image-viewer__name" title={activeFile.file_name}>{activeFile.file_name}</span>
                  <button
                    type="button"
                    className="foros-image-viewer__zoom"
                    onClick={() => setZoomImageOpen(true)}
                  >
                    Ampliar
                  </button>
                </div>
              </>
            ) : (
              <div className="foros-fallback-viewer">
                <HomeIcon name="file" size={28} />
                <p style={{ margin: 0, fontWeight: 600 }}>{activeFile.file_name}</p>
                <p style={{ margin: 0, color: 'var(--color-muted)', fontSize: '0.9rem' }}>
                  Este tipo de archivo no tiene vista previa integrada.
                </p>
                <a
                  href={activeFileUrl}
                  download={activeFile.file_name}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="button save-plan-btn"
                  style={{ textDecoration: 'none' }}
                >
                  <HomeIcon name="download" size={16} />
                  <span>Descargar archivo</span>
                </a>
              </div>
            )
          ) : (
            <div className="foros-fallback-viewer">
              <p>No hay vista previa disponible.</p>
            </div>
          )}
        </main>

        {isImage && activeFile && (
          <dialog
            ref={zoomDialogRef}
            className="foros-image-lightbox"
            aria-label={activeFile.file_name}
            onCancel={e => { e.preventDefault(); setZoomImageOpen(false); }}
            onClick={e => { if (e.target === zoomDialogRef.current) setZoomImageOpen(false); }}
          >
            <div className="foros-image-lightbox__head">
              <span>{activeFile.file_name}</span>
              <button
                type="button"
                className="foros-image-viewer__zoom"
                onClick={() => setZoomImageOpen(false)}
              >
                Cerrar
              </button>
            </div>
            <img src={activeFileUrl} alt={activeFile.file_name} className="foros-image-lightbox__img" />
          </dialog>
        )}

        {/* COLUMNA DERECHA: SIDEBAR DE VALORACIÓN Y COMENTARIOS */}
        <aside className="foros-reader-sidebar">
          {/* Valoración / Votos del material o consulta */}
          <section className="foros-sidebar-section">
            <div className="foros-sidebar-rating">
              <p className="eyebrow" style={{ margin: 0 }}>
                {post.type !== 'MATERIAL' ? 'VALORACIÓN DE LA CONSULTA' : 'VALORACIÓN DEL RECURSO'}
              </p>
              <RatingButtons
                contentType={ratingContentType(post.type)}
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
          <section className="foros-sidebar-section" ref={repliesTopRef}>
            <div className="home-panel__header" style={{ padding: 0, marginBottom: 12 }}>
              <h3>{post.type !== 'MATERIAL' ? `Respuestas (${comments.length})` : `Comentarios (${comments.length})`}</h3>
            </div>

            {sharedMissingNotice}
            <div className="foros-comments-list">
              {visibleComments.map(comment => (
                <div key={comment.id} {...commentCardProps(comment)}>
                  <div className="foros-comment-card__header">
                    <div className="foros-author">
                      <UserAvatar
                        className="foros-avatar"
                        style={{ width: 32, height: 32, fontSize: '0.8rem' }}
                        name={comment.author.name}
                        avatarUrl={comment.author.avatar_url}
                        alt={comment.author.name}
                        ariaHidden={false}
                      />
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
            {renderCommentsPager()}

            {/* Formulario para agregar comentario */}
            <form onSubmit={handleCommentSubmit} className="foros-form" style={{ marginTop: 16 }}>
              <div className="foros-field">
                <label htmlFor="reader-reply-body" className="field-label">
                  {post.type !== 'MATERIAL' ? 'Dejá tu respuesta' : 'Dejá tu comentario'} {!newComment.trim() && <span className="opcional-tag">Opcional</span>}
                </label>
                <ForumRichEditor
                  id="reader-reply-body"
                  compact
                  rows={3}
                  maxLength={4000}
                  placeholder={
                    post.type !== 'MATERIAL'
                      ? 'Escribí una respuesta constructiva para ayudar…'
                      : 'Escribí una respuesta o comentario constructivo…'
                  }
                  value={newComment}
                  onChange={setNewComment}
                />
                <small className="foros-reply-counter">
                  {newComment.length}/4000 caracteres
                  <strong role="status">{newComment.length === 4000 ? ' · Llegaste al límite.' : ''}</strong>
                </small>
              </div>
              <div className="foros-form-error-slot" aria-live="polite">
                {commentError && <p className="inline-error-message" role="alert">{commentError}</p>}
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