import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { http } from '../../api/http';
import { HomeIcon } from '../Icons';
import UserAvatar from '../UserAvatar';
import RatingButtons from './RatingButtons';
import CommentMenu from './CommentMenu';
import CommentEditor from './CommentEditor';
import ForumRichEditor from './ForumRichEditor';
import ForumRichText from './ForumRichText';
import ReportContent, { type ReportTarget } from './ReportContent';
import ShareCommentDialog from './ShareCommentDialog';
import { copyToClipboard } from './forumLinks';
import type { CommentsPage, ForumComment } from './types';

interface Props {
  comment: ForumComment;
  rootId: number;
  rootTitle: string;
  /** Nivel de indentación visual (0 = comentario de primer nivel). */
  indent?: number;
  variant?: 'card' | 'row';
  /** Permite desplegar el subárbol (se desactiva en la página del comentario, que ya lista las respuestas). */
  expandable?: boolean;
  onMutated: () => void;
  onExpandedChange?: (id: number | null) => void;
  isActiveExpanded?: boolean;
}

function formatDateTime(iso: string) {
  return new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: 'short', year: 'numeric' }).format(new Date(iso));
}

export default function CommentCard({
  comment, rootId, rootTitle, indent = 0, variant = 'card', expandable = true, onMutated,
  onExpandedChange, isActiveExpanded = false,
}: Props) {
  const navigate = useNavigate();
  const [editing, setEditing] = useState(false);
  const [replying, setReplying] = useState(false);
  const [reply, setReply] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');
  const [copied, setCopied] = useState<string | null>(null);
  const [share, setShare] = useState(false);
  const [report, setReport] = useState<ReportTarget | null>(null);
  const [expanded, setExpanded] = useState(false);
  const [replies, setReplies] = useState<ForumComment[]>([]);
  const [replyPage, setReplyPage] = useState(0);
  const [replyTotal, setReplyTotal] = useState(0);
  const [loadingReplies, setLoadingReplies] = useState(false);

  const threadUrl = `/foros/p/${comment.id}`;

  async function loadReplies(page: number) {
    setLoadingReplies(true);
    try {
      const data = await http.get<CommentsPage>(`/api/forums/posts/${comment.id}/replies?page=${page}&size=10`);
      setReplies(prev => page === 0 ? data.items : [...prev, ...data.items]);
      setReplyPage(page);
      setReplyTotal(data.total_elements);
      if (!expanded) onExpandedChange?.(comment.id);
      setExpanded(true);
    } catch {
      setError('No se pudieron cargar las respuestas.');
    } finally {
      setLoadingReplies(false);
    }
  }

  function collapse() {
    setExpanded(false);
    // No pisar el hilo activo si se colapsa otro distinto del que tiene el botón flotante.
    if (isActiveExpanded) onExpandedChange?.(null);
  }

  async function toggleExpanded() {
    if (expanded) {
      collapse();
      return;
    }
    if (replies.length === 0 || replyTotal > replies.length) {
      await loadReplies(0);
    } else {
      onExpandedChange?.(comment.id);
      setExpanded(true);
    }
  }

  async function saveEdit(body: string) {
    await http.put(`/api/forums/posts/${rootId}/comments/${comment.id}`, { body });
    setEditing(false);
    onMutated();
  }

  async function remove() {
    try {
      await http.delete(`/api/forums/posts/${rootId}/comments/${comment.id}`);
      onMutated();
    } catch {
      setError('No se pudo eliminar el comentario.');
    }
  }

  async function setAccepted(accepted: boolean) {
    try {
      const method = accepted ? 'POST' : 'DELETE';
      await http.request(method, `/api/forums/posts/${rootId}/comments/${comment.id}/accept`);
      onMutated();
    } catch {
      setError('No se pudo actualizar la respuesta aceptada.');
    }
  }

  async function submitReply(event: FormEvent) {
    event.preventDefault();
    if (sending || !reply.trim()) return;
    setSending(true);
    setError('');
    try {
      await http.post(`/api/forums/posts/${comment.id}/comments`, { body: reply.trim() });
      setReply('');
      setReplying(false);
      if (expanded) await loadReplies(0);
      onMutated();
    } catch {
      setError('No se pudo enviar tu respuesta.');
    } finally {
      setSending(false);
    }
  }

  function copyText() {
    copyToClipboard(comment.body)
      .then(() => setCopied('Texto copiado.'))
      .catch(() => setCopied('No se pudo copiar.'));
  }

  const canExpand = expandable && comment.descendants_count > comment.preview_replies.length;

  return (
    <article
      id={`comentario-${comment.id}`}
      className={`foros-comment-card${comment.accepted ? ' foros-comment-card--accepted' : ''}${indent > 0 ? ' foros-comment-card--nested' : ''}`}
      style={indent ? ({ '--comment-indent': indent } as React.CSSProperties) : undefined}
    >
      <header className="foros-comment-card__header">
        <div className="foros-author">
          <UserAvatar
            className="foros-avatar"
            style={{ width: 32, height: 32, fontSize: '0.8rem' }}
            name={comment.author.name}
            avatarUrl={comment.author.avatar_url}
            alt={comment.author.name}
            ariaHidden={false}
          />
          <div className="foros-author__info">
            <Link to={`/perfil/${comment.author.id}`} className="foros-author__name">{comment.author.name}</Link>
            <div className="foros-comment-card__meta">
              <span className="foros-author__date">{formatDateTime(comment.created_at)}</span>
              <Link to={threadUrl} className="foros-comment-thread-link">Ver hilo</Link>
            </div>
          </div>
        </div>
        <div className="foros-comment-card__tools">
          {comment.accepted && (
            <span className="foros-accepted-badge" title="Respuesta aceptada por el autor">
              <span aria-hidden="true">✓</span> Aceptada
            </span>
          )}
          <CommentMenu
            mine={comment.can_delete}
            onViewThread={() => navigate(threadUrl)}
            onShare={() => setShare(true)}
            onCopyText={copyText}
            onReport={() => setReport({ kind: 'comments', id: comment.id })}
            onEdit={() => setEditing(true)}
            onDelete={remove}
          />
        </div>
      </header>

      {editing ? (
        <CommentEditor initialBody={comment.body} onCancel={() => setEditing(false)} onSave={saveEdit} />
      ) : (
        <div className="foros-comment-card__body"><ForumRichText content={comment.body} /></div>
      )}

      <div className="foros-comment-card__footer">
        <div className="foros-comment-rating-group">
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
            hideEmptyLabel
          />
          {comment.replies_count > 0 && (
            <span className="foros-reply-count" aria-label={`${comment.replies_count} ${comment.replies_count === 1 ? 'respuesta' : 'respuestas'}`}>
              <HomeIcon name="message" size={13} /> {comment.replies_count}
            </span>
          )}
        </div>
        <div className="foros-comment-actions">
          <button type="button" className="foros-comment-action" onClick={() => setReplying(value => !value)}>
            Responder
          </button>
          {comment.can_accept && (
            <button type="button" className="foros-comment-action foros-comment-action--accept"
              onClick={() => setAccepted(!comment.accepted)}>
              {comment.accepted ? 'Quitar aceptada' : 'Marcar como aceptada'}
            </button>
          )}
        </div>
      </div>

      {copied && <p className="foros-comment-hint" role="status">{copied}</p>}
      {error && <p className="inline-error-message" role="alert">{error}</p>}

      {replying && (
        <form className="foros-comment-reply-form" onSubmit={submitReply}>
          <ForumRichEditor
            compact
            autoFocus
            rows={3}
            maxLength={4000}
            ariaLabel={`Responder a ${comment.author.name}`}
            placeholder={`Respondé a ${comment.author.name}…`}
            value={reply}
            onChange={setReply}
          />
          <div className="foros-comment-editor__actions">
            <button type="button" className="btn btn--secondary" onClick={() => setReplying(false)}>Cancelar</button>
            <button type="submit" className="button" disabled={sending || !reply.trim()}>
              {sending ? 'Enviando…' : 'Responder'}
            </button>
          </div>
        </form>
      )}

      {variant === 'card' && comment.preview_replies.length > 0 && (
        <div className="foros-comment-previews">
          {comment.preview_replies.map(child => (
            <CommentCard
              key={child.id}
              comment={child}
              rootId={rootId}
              rootTitle={rootTitle}
              indent={indent + child.depth - comment.depth}
              variant="row"
              onMutated={onMutated}
            />
          ))}
        </div>
      )}

      {variant === 'card' && canExpand && (
        <button type="button" className="foros-comment-expand" onClick={toggleExpanded} disabled={loadingReplies}>
          {expanded ? 'Ocultar respuestas' : `Ver más respuestas (${comment.descendants_count})`}
        </button>
      )}

      {variant === 'card' && expanded && (
        <div className="foros-comment-expanded">
          {replies.filter(child => !comment.preview_replies.some(preview => preview.id === child.id)).map(child => (
            <CommentCard
              key={child.id}
              comment={child}
              rootId={rootId}
              rootTitle={rootTitle}
              indent={indent + child.depth - comment.depth}
              variant="row"
              onMutated={onMutated}
            />
          ))}
          {replies.length < replyTotal && (
            <button type="button" className="foros-comment-expand" disabled={loadingReplies}
              onClick={() => loadReplies(replyPage + 1)}>
              {loadingReplies ? 'Cargando…' : `Ver ${Math.min(10, replyTotal - replies.length)} respuestas más`}
            </button>
          )}
        </div>
      )}

      {variant === 'card' && expanded && isActiveExpanded && (
        <button type="button" className="foros-comment-floating-collapse" onClick={collapse}>
          Ocultar respuestas
        </button>
      )}

      {share && (
        <ShareCommentDialog
          postTitle={rootTitle}
          comment={comment}
          onClose={() => setShare(false)}
          onShared={() => setShare(false)}
        />
      )}
      {report && (
        <ReportContent target={report} onClose={() => setReport(null)} onReported={() => setReport(null)} />
      )}
    </article>
  );
}
