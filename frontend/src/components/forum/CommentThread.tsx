import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { http } from '../../api/http';
import { HomeIcon } from '../Icons';
import CommentCard from './CommentCard';
import ForumRichEditor from './ForumRichEditor';
import type { CommentsPage, ForumComment } from './types';

const PAGE_SIZE = 10;
const INITIAL_VISIBLE = 5;

interface Props {
  /** Publicación raíz del hilo (para editar, borrar y aceptar respuestas). */
  rootId: number;
  /** Post o comentario al que pertenecen las respuestas listadas. */
  parentId: number;
  rootTitle: string;
  isMaterial: boolean;
}

export default function CommentThread({ rootId, parentId, rootTitle, isMaterial }: Props) {
  const [items, setItems] = useState<ForumComment[]>([]);
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);
  const [visible, setVisible] = useState(INITIAL_VISIBLE);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reply, setReply] = useState('');
  const [sending, setSending] = useState(false);
  const [formError, setFormError] = useState('');
  const [success, setSuccess] = useState(false);
  const [expandedCardId, setExpandedCardId] = useState<number | null>(null);

  const load = useCallback(async (nextPage: number) => {
    setLoading(true);
    try {
      const data = await http.get<CommentsPage>(
        `/api/forums/posts/${parentId}/comments?page=${nextPage}&size=${PAGE_SIZE}`);
      setItems(prev => nextPage === 0 ? data.items : [...prev, ...data.items]);
      setPage(nextPage);
      setTotal(data.total_elements);
      setError('');
    } catch {
      setError('No se pudieron cargar las respuestas.');
    } finally {
      setLoading(false);
    }
  }, [parentId]);

  useEffect(() => {
    setItems([]);
    setPage(0);
    setVisible(INITIAL_VISIBLE);
    void load(0);
  }, [load]);

  const refresh = useCallback(() => {
    void load(0);
  }, [load]);

  function showMore() {
    if (visible < items.length) {
      setVisible(items.length);
      return;
    }
    if (items.length < total) {
      void load(page + 1).then(() => setVisible(items.length + PAGE_SIZE));
    }
  }

  async function submitReply(event: FormEvent) {
    event.preventDefault();
    if (sending || !reply.trim()) return;
    setSending(true);
    setFormError('');
    try {
      await http.post(`/api/forums/posts/${parentId}/comments`, { body: reply.trim() });
      setReply('');
      setSuccess(true);
      window.setTimeout(() => setSuccess(false), 2500);
      refresh();
    } catch {
      setFormError('No se pudo enviar tu respuesta.');
    } finally {
      setSending(false);
    }
  }

  const visibleItems = items.slice(0, visible);
  const hasMore = visible < items.length || items.length < total;

  return (
    <section className="foros-thread-replies" aria-label="Respuestas">
      <div className="foros-thread-replies-header">
        <h2>
          {total > 0 && (
            <span className="foros-reply-count" aria-label={`${total} ${total === 1 ? 'respuesta' : 'respuestas'}`}>
              <HomeIcon name="message" size={18} /> {total}
            </span>
          )}
          <span>{isMaterial ? 'Comentarios' : 'Respuestas'}</span>
        </h2>
      </div>

      {error && <p className="inline-error-message" role="alert">{error}</p>}
      {success && <p className="foros-comment-hint" role="status">Respuesta agregada.</p>}

      <div className="foros-comments-list">
        {loading && items.length === 0
          ? <p className="foros-comment-hint">Cargando respuestas…</p>
          : visibleItems.length === 0
            ? (
              <div className="home-empty home-empty--compact" style={{
                padding: '32px 16px', background: 'var(--app-surface)',
                border: '1px solid var(--app-border)', borderRadius: '12px',
              }}>
                <p style={{ margin: 0, color: 'var(--color-muted)' }}>
                  {isMaterial
                    ? 'Todavía no hay comentarios. ¡Sé la primera persona en comentar!'
                    : 'Todavía no hay respuestas. ¡Sé la primera persona en responder y ayudar!'}
                </p>
              </div>
            )
            : visibleItems.map(comment => (
              <CommentCard
                key={comment.id}
                comment={comment}
                rootId={rootId}
                rootTitle={rootTitle}
                onMutated={refresh}
                isActiveExpanded={expandedCardId === comment.id}
                onExpandedChange={setExpandedCardId}
              />
            ))}
      </div>

      {hasMore && (
        <div className="foros-comments-pager">
          <span className="foros-comments-pager__info">
            Mostrando {visibleItems.length} de {total} (por relevancia)
          </span>
          <div className="foros-comments-pager__actions">
            <button type="button" className="foros-comments-pager__btn" onClick={showMore} disabled={loading}>
              {loading ? 'Cargando…' : 'Mostrar más'}
            </button>
          </div>
        </div>
      )}

      <div className="foros-thread-reply-form">
        <h3 style={{ margin: '0 0 12px 0', fontSize: '1.1rem', fontWeight: 700 }}>
          {isMaterial ? 'Dejá tu comentario' : 'Dejá tu respuesta'}
        </h3>
        <form onSubmit={submitReply} className="foros-form">
          <div className="foros-field">
            <ForumRichEditor
              rows={4}
              maxLength={4000}
              ariaLabel={isMaterial ? 'Dejá tu comentario' : 'Dejá tu respuesta'}
              placeholder={isMaterial ? 'Escribí un comentario constructivo…' : 'Escribí una respuesta clara para ayudar con esta consulta…'}
              value={reply}
              onChange={setReply}
            />
            <small className="foros-reply-counter">
              {reply.length}/4000 caracteres
              <strong role="status">{reply.length === 4000 ? ' · Llegaste al límite.' : ''}</strong>
            </small>
          </div>
          <div className="foros-form-error-slot" aria-live="polite">
            {formError && <p className="inline-error-message" role="alert">{formError}</p>}
          </div>
          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 12 }}>
            <button type="submit" className="button save-plan-btn" disabled={sending || !reply.trim()}>
              {sending ? 'Enviando…' : 'Publicar respuesta'}
            </button>
          </div>
        </form>
      </div>
    </section>
  );
}
