import PageHeading from '../components/PageHeading';
import UserAvatar from '../components/UserAvatar';
import { http } from '../api/http';
import { formatMaterialKind } from '../api/library';
import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import RatingButtons from '../components/forum/RatingButtons';
import ReportContent, { type ReportTarget } from '../components/forum/ReportContent';
import CommentCard from '../components/forum/CommentCard';
import CommentThread from '../components/forum/CommentThread';
import ForumRichText from '../components/forum/ForumRichText';
import RelatedSuggestions from '../components/forum/RelatedSuggestions';
import SaveToLibraryButton from '../components/library/SaveToLibraryButton';
import { ratingContentType, type ForumComment, type PostTag } from '../components/forum/types';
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

interface CommentContext {
  id: number;
  author: Author;
  body: string;
  created_at: string;
}

interface PostDetail {
  id: number;
  type: 'QUESTION' | 'MATERIAL' | 'COMMENT' | null;
  title: string | null;
  body: string;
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
  parent_id: number | null;
  root_id: number | null;
  depth: number;
  accepted: boolean;
  can_accept: boolean;
  can_delete: boolean;
  context_post: { id: number; title: string | null } | null;
  context_parent: CommentContext | null;
}

function formatDateTime(iso: string) {
  return new Intl.DateTimeFormat('es-AR', {
    day: '2-digit', month: 'short', year: 'numeric',
  }).format(new Date(iso));
}

/** “Volver” real al origen (feed, búsqueda, activity, post anterior); si no hay historial interno, va a la materia. */
function BackToSource({ fallbackTo, subjectCode }: { fallbackTo: string; subjectCode: string }) {
  const navigate = useNavigate();
  const { key } = useLocation();
  const style = { display: 'inline-flex', alignItems: 'center', gap: 6 } as const;

  if (key === 'default') {
    return (
      <Link to={fallbackTo} className="foros-breadcrumb" style={style}>
        <HomeIcon name="arrow-left" size={14} /> Volver a {subjectCode}
      </Link>
    );
  }

  return (
    <button type="button" className="foros-breadcrumb foros-breadcrumb--button" style={style}
      onClick={() => navigate(-1)}>
      <HomeIcon name="arrow-left" size={14} /> Volver
    </button>
  );
}

function asCommentCard(post: PostDetail): ForumComment {
  return {
    id: post.id,
    parent_id: post.parent_id,
    root_id: post.root_id,
    depth: post.depth,
    author: post.author,
    body: post.body,
    created_at: post.created_at,
    can_delete: post.can_delete,
    accepted: post.accepted,
    can_accept: post.can_accept,
    likes_count: post.likes_count,
    dislikes_count: post.dislikes_count,
    vote_by_me: post.vote_by_me,
    replies_count: post.comments_count,
    descendants_count: post.comments_count,
    preview_replies: [],
  };
}

export default function PostDetailPage() {
  const { postId } = useParams();
  const navigate = useNavigate();
  const { hash } = useLocation();
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null);
  const [post, setPost] = useState<PostDetail | null>(null);
  const [activeFileId, setActiveFileId] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [zoomImageOpen, setZoomImageOpen] = useState(false);
  const zoomDialogRef = useRef<HTMLDialogElement | null>(null);

  const load = () => {
    if (!postId) return Promise.resolve(null);
    return http.get<PostDetail>(`/api/forums/posts/${postId}`, { fallbackError: 'No se pudo cargar la publicación' })
      .then(data => {
        setPost(data);
        setActiveFileId(data.files?.[0]?.id ?? null);
        setError(null);
        return data;
      })
      .catch(err => { setError(err.message); return null; });
  };

  useEffect(() => {
    setLoading(true);
    setReportTarget(null);
    setZoomImageOpen(false);
    load().finally(() => setLoading(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [postId]);

  // Compatibilidad con links viejos: /foros/p/:rootId#comentario-:commentId
  useEffect(() => {
    const match = hash.match(/^#comentario-(\d+)$/);
    if (!match || !post || post.type === 'COMMENT') return;
    const commentId = Number(match[1]);
    http.get<PostDetail>(`/api/forums/posts/${commentId}`)
      .then(comment => {
        if (comment.type === 'COMMENT') {
          navigate(`/foros/p/${commentId}`, { replace: true });
        } else {
          document.getElementById(`comentario-${commentId}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
        }
      })
      .catch(() => undefined);
  }, [hash, post, navigate]);

  useEffect(() => {
    const dialog = zoomDialogRef.current;
    if (!dialog) return;
    if (zoomImageOpen && !dialog.open) dialog.showModal();
    else if (!zoomImageOpen && dialog.open) dialog.close();
  }, [zoomImageOpen]);

  const toggleOutdated = async () => {
    if (!post) return;
    try {
      await http.patch(`/api/forums/posts/${post.id}/outdated`, { outdated: !post.outdated });
      setPost(prev => prev ? { ...prev, outdated: !prev.outdated } : prev);
    } catch {
      // Error silencioso
    }
  };

  if (loading) return <div className="home-page foros-page"><p className="lead">Cargando recurso…</p></div>;
  if (error || !post) return <div className="home-page foros-page"><h2>Publicación no encontrada</h2></div>;

  const hasFiles = Boolean(post.files && post.files.length > 0);
  const activeFile = hasFiles ? (post.files?.find(f => f.id === activeFileId) || post.files?.[0]) : null;
  const activeFileUrl = activeFile ? `/api/storage/${activeFile.file_path}` : '';
  const isPdf = activeFile?.mime_type?.includes('pdf') || activeFile?.file_name?.toLowerCase().endsWith('.pdf');
  const isImage = activeFile?.mime_type?.startsWith('image/') || /\.(png|jpe?g|webp|gif)$/i.test(activeFile?.file_name || '');
  const backLink = post.professorship ? `/foros/c/${post.professorship.id}` : `/foros/m/${post.subject.code}`;
  const rootId = post.root_id ?? post.id;
  const isMaterial = post.type === 'MATERIAL';

  const tagList = !isMaterial && (post.tags?.length ?? 0) > 0 && (
    <div className="foros-post-tags">
      {post.tags.map(tag => (
        <Link key={tag.slug} to={`/foros/m/${post.subject.code}?tag=${tag.slug}`} className="foros-tag">#{tag.name}</Link>
      ))}
    </div>
  );

  const reportDialog = reportTarget && (
    <ReportContent target={reportTarget} onClose={() => setReportTarget(null)} onReported={() => setReportTarget(null)} />
  );
  const reportPostButton = !post.can_mark_outdated && post.type !== 'COMMENT' && (
    <button type="button" className="button" onClick={() => setReportTarget({ kind: 'posts', id: post.id })}>
      Reportar publicación
    </button>
  );

  // ------------------------------------------------------------------ página de un comentario
  if (post.type === 'COMMENT') {
    return (
      <div className="home-page foros-page">
        {reportDialog}
        <div className="foros-thread-container">
          <nav className="foros-comment-nav">
            <BackToSource fallbackTo={backLink} subjectCode={post.subject.code} />
            {post.context_post && (
              <Link to={`/foros/p/${post.context_post.id}`} className="foros-comment-nav__original">
                Ver publicación original
              </Link>
            )}
          </nav>

          {post.context_post && (
            <p className="foros-comment-context">
              En respuesta a: <Link to={`/foros/p/${post.context_post.id}`}>{post.context_post.title || 'Consulta'}</Link>
            </p>
          )}
          {post.context_parent && (
            <blockquote className="foros-comment-context-parent">
              <Link to={`/foros/p/${post.context_parent.id}`}>
                <strong>{post.context_parent.author.name}</strong> · {formatDateTime(post.context_parent.created_at)}
              </Link>
              <p>{post.context_parent.body.slice(0, 220)}{post.context_parent.body.length > 220 ? '…' : ''}</p>
            </blockquote>
          )}

          <CommentCard
            comment={asCommentCard(post)}
            rootId={rootId}
            rootTitle={post.context_post?.title || ''}
            expandable={false}
            onMutated={() => { void load(); }}
          />

          <CommentThread
            rootId={rootId}
            parentId={post.id}
            rootTitle={post.context_post?.title || ''}
            isMaterial={false}
          />
        </div>
      </div>
    );
  }

  const threadForm = (
    <CommentThread
      rootId={rootId}
      parentId={post.id}
      rootTitle={post.title || ''}
      isMaterial={isMaterial}
    />
  );

  // ------------------------------------------------------------------ sin archivos adjuntos
  if (!hasFiles) {
    return (
      <div className="home-page foros-page">
        {reportDialog}
        <div className="foros-thread-container">
          <BackToSource fallbackTo={backLink} subjectCode={post.subject.code} />

          <article className="foros-thread-card">
            <header className="foros-thread-header">
              <div className="foros-meta">
                <span className={`foros-badge foros-badge--${isMaterial ? 'material' : 'question'}`}>
                  {isMaterial ? 'Material de estudio' : 'Consulta'}
                  {post.material_kind ? ` · ${formatMaterialKind(post.material_kind)}` : ''}
                </span>
                {post.topic && <span className="foros-badge foros-badge--topic">#{post.topic.name}</span>}
                <span>{post.professorship?.name || 'General de la materia'}</span>
              </div>
              <PageHeading title={post.title || ''} />
              {tagList}
              <div className="foros-author" style={{ marginTop: 4 }}>
                <UserAvatar className="foros-avatar" name={post.author.name} avatarUrl={post.author.avatar_url}
                  alt={post.author.name} ariaHidden={false} />
                <div className="foros-author__info">
                  <span className="foros-author__name">{post.author.name}</span>
                  <span className="foros-author__date">Publicado el {formatDateTime(post.created_at)}</span>
                </div>
              </div>
            </header>

            <div className="foros-thread-body"><ForumRichText content={post.body} /></div>

            {post.links && post.links.length > 0 && (
              <div className="foros-attachments">
                <h4>Links adjuntos</h4>
                <div className="foros-files-grid">
                  {post.links.map(link => (
                    <div key={link.id} className="foros-file-card">
                      <div className="foros-file-info">
                        <span className="foros-file-icon">🔗</span>
                        <div className="foros-file-details">
                          <a href={link.url} target="_blank" rel="noopener noreferrer" className="foros-file-name">{link.url}</a>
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
                  <button type="button" className="button" onClick={toggleOutdated}>
                    {post.outdated ? 'Marcar como vigente' : 'Marcar como desactualizado'}
                  </button>
                )}
              </div>
              <div className="foros-thread-actions__rating">
                <RatingButtons
                  contentType={ratingContentType(post.type)}
                  contentId={post.id}
                  initialSummary={{
                    likes: post.likes_count, dislikes: post.dislikes_count,
                    total: post.likes_count + post.dislikes_count,
                    noRatings: post.likes_count + post.dislikes_count === 0,
                  }}
                  initialVoteByMe={post.vote_by_me}
                  onChange={(summary, voteByMe) => setPost(curr => curr ? {
                    ...curr, likes_count: summary.likes, dislikes_count: summary.dislikes, vote_by_me: voteByMe,
                  } : curr)}
                />
              </div>
            </footer>
          </article>

          <div>{threadForm}</div>

          <RelatedSuggestions postId={post.id} professorshipId={post.professorship?.id ?? null} />
        </div>
      </div>
    );
  }

  // ------------------------------------------------------------------ con archivo adjunto
  return (
    <div className="home-page foros-page foros-reader-page">
      {reportDialog}
      <header className="foros-reader-topbar">
        <div className="foros-reader-topbar__left">
          <BackToSource fallbackTo={backLink} subjectCode={post.subject.code} />
          <div className="foros-reader-title-box">
            <span className={`foros-reader-icon foros-reader-icon--${!isMaterial ? 'blue' : 'green'}`} aria-hidden="true">
              <HomeIcon name={!isMaterial ? 'message' : 'file'} size={22} />
            </span>
            <div>
              <PageHeading title={post.title || ''} />
              {tagList}
              <span className="foros-reader-subtitle">
                Publicado el {formatDateTime(post.created_at)} por <Link to={`/perfil/${post.author.id}`} className="foros-author-link">{post.author.name}</Link>
              </span>
              {post.body && <div className="foros-reader-topbar-desc"><ForumRichText content={post.body} /></div>}
              {post.links && post.links.length > 0 && (
                <div className="foros-attachments" style={{ marginTop: 12 }}>
                  <h4 style={{ margin: '0 0 8px 0', fontSize: '0.9rem', fontWeight: 600 }}>Links adjuntos</h4>
                  <div className="foros-files-grid">
                    {post.links.map(link => (
                      <div key={link.id} className="foros-file-card">
                        <div className="foros-file-info">
                          <span className="foros-file-icon">🔗</span>
                          <div className="foros-file-details">
                            <a href={link.url} target="_blank" rel="noopener noreferrer" className="foros-file-name">{link.url}</a>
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
            <a href={activeFileUrl} download={activeFile.file_name} target="_blank" rel="noopener noreferrer"
              className="button save-plan-btn" style={{ textDecoration: 'none' }}>
              <HomeIcon name="download" size={16} />
              <span>{isPdf ? 'Descargar PDF' : isImage ? 'Descargar imagen' : 'Descargar archivo'}</span>
            </a>
          )}
        </div>
      </header>

      {post.files && post.files.length > 1 && (
        <div className="foros-reader-tabs-bar">
          {post.files.map(file => (
            <button key={file.id} type="button"
              className={`foros-preview-tab ${file.id === activeFile?.id ? 'foros-preview-tab--active' : ''}`}
              onClick={() => setActiveFileId(file.id)}>
              <HomeIcon name="file" size={16} /><span>{file.file_name}</span>
            </button>
          ))}
        </div>
      )}

      <div className={`foros-reader-container${!isPdf ? ' foros-reader-container--media' : ''}`}>
        <main className={`foros-reader-canvas${isImage ? ' foros-reader-canvas--image' : !isPdf ? ' foros-reader-canvas--fallback' : ''}`}>
          {activeFile ? (
            isPdf ? (
              <iframe src={`${activeFileUrl}#toolbar=1&navpanes=0`} title={activeFile.file_name} className="foros-reader-iframe" />
            ) : isImage ? (
              <>
                <div className="foros-image-viewer">
                  <button type="button" className="foros-image-viewer__trigger" onClick={() => setZoomImageOpen(true)}
                    title="Ampliar imagen" aria-label={`Ampliar imagen ${activeFile.file_name}`}>
                    <img src={activeFileUrl} alt={activeFile.file_name} />
                  </button>
                </div>
                <div className="foros-image-viewer__bar">
                  <span className="foros-image-viewer__name" title={activeFile.file_name}>{activeFile.file_name}</span>
                  <button type="button" className="foros-image-viewer__zoom" onClick={() => setZoomImageOpen(true)}>Ampliar</button>
                </div>
              </>
            ) : (
              <div className="foros-fallback-viewer">
                <HomeIcon name="file" size={28} />
                <p style={{ margin: 0, fontWeight: 600 }}>{activeFile.file_name}</p>
                <p style={{ margin: 0, color: 'var(--color-muted)', fontSize: '0.9rem' }}>
                  Este tipo de archivo no tiene vista previa integrada.
                </p>
                <a href={activeFileUrl} download={activeFile.file_name} target="_blank" rel="noopener noreferrer"
                  className="button save-plan-btn" style={{ textDecoration: 'none' }}>
                  <HomeIcon name="download" size={16} /><span>Descargar archivo</span>
                </a>
              </div>
            )
          ) : <div className="foros-fallback-viewer"><p>No hay vista previa disponible.</p></div>}
        </main>

        {isImage && activeFile && (
          <dialog ref={zoomDialogRef} className="foros-image-lightbox" aria-label={activeFile.file_name}
            onCancel={e => { e.preventDefault(); setZoomImageOpen(false); }}
            onClick={e => { if (e.target === zoomDialogRef.current) setZoomImageOpen(false); }}>
            <div className="foros-image-lightbox__head">
              <span>{activeFile.file_name}</span>
              <button type="button" className="foros-image-viewer__zoom" onClick={() => setZoomImageOpen(false)}>Cerrar</button>
            </div>
            <img src={activeFileUrl} alt={activeFile.file_name} className="foros-image-lightbox__img" />
          </dialog>
        )}

        <aside className="foros-reader-sidebar">
          <section className="foros-sidebar-section">
            <div className="foros-sidebar-rating">
              <p className="eyebrow" style={{ margin: 0 }}>
                {isMaterial ? 'VALORACIÓN DEL RECURSO' : 'VALORACIÓN DE LA CONSULTA'}
              </p>
              <RatingButtons
                contentType={ratingContentType(post.type)}
                contentId={post.id}
                initialSummary={{
                  likes: post.likes_count, dislikes: post.dislikes_count,
                  total: post.likes_count + post.dislikes_count,
                  noRatings: post.likes_count + post.dislikes_count === 0,
                }}
                initialVoteByMe={post.vote_by_me}
                onChange={(summary, voteByMe) => setPost(curr => curr ? {
                  ...curr, likes_count: summary.likes, dislikes_count: summary.dislikes, vote_by_me: voteByMe,
                } : curr)}
              />
            </div>
          </section>

          <hr style={{ border: 'none', borderTop: '1px solid var(--app-border)', margin: '16px 0' }} />

          <section className="foros-sidebar-section">{threadForm}</section>

          <RelatedSuggestions postId={post.id} professorshipId={post.professorship?.id ?? null} />
        </aside>
      </div>
    </div>
  );
}
