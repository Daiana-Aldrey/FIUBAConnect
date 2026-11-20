import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { chatApi } from '../../api/chat';
import { connectionsApi, type UserConnectionDTO } from '../../api/connections';
import { useModalDialog } from '../../hooks/useModalDialog';
import { MIN_SEARCH_HINT, isQueryTooShort } from '../../utils/search';
import ForumRichText from './ForumRichText';
import { commentUrl } from './forumLinks';

const NOTE_LIMIT = 500;
const EXCERPT_LIMIT = 280;

const normalize = (text: string) => text.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();

// El chat guarda los mensajes en una sola línea, por eso las partes van separadas por " · "
function buildMessage(note: string, postId: number, postTitle: string, comment: { id: number; body: string; author: { name: string } }) {
  const text = comment.body.replace(/\s+/g, ' ').trim();
  const excerpt = text.length > EXCERPT_LIMIT ? `${text.slice(0, EXCERPT_LIMIT).trimEnd()}…` : text;
  return [note.trim(), `Comentario de ${comment.author.name} en "${postTitle}": "${excerpt}"`, commentUrl(postId, comment.id)]
    .filter(Boolean).join(' · ');
}

export default function ShareCommentDialog({ postId, postTitle, comment, onClose, onShared }: {
  postId: number;
  postTitle: string;
  comment: { id: number; body: string; author: { name: string } };
  onClose: () => void;
  onShared: (count: number) => void;
}) {
  const search = useRef<HTMLInputElement>(null);
  const dialog = useModalDialog(search);
  const [connections, setConnections] = useState<UserConnectionDTO[] | null>(null);
  const [loadError, setLoadError] = useState('');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [note, setNote] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    connectionsApi.getConnections()
      .then(list => setConnections([...list].sort((a, b) => a.userName.localeCompare(b.userName, 'es'))))
      .catch(() => setLoadError('No se pudieron cargar tus conexiones.'));
  }, []);

  const searchTooShort = isQueryTooShort(query);
  const words = normalize(query).trim().split(/\s+/).filter(Boolean);
  const visible = searchTooShort
    ? []
    : (connections ?? []).filter(c => words.every(word => normalize(c.userName).includes(word)));

  function toggle(userId: number) {
    setSelected(prev => {
      const next = new Set(prev);
      if (next.has(userId)) next.delete(userId); else next.add(userId);
      return next;
    });
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (sending || selected.size === 0) return;
    setSending(true);
    setError('');
    const message = buildMessage(note, postId, postTitle, comment);
    const failed: string[] = [];
    for (const userId of selected) {
      try {
        const conversation = await chatApi.getOrCreateConversation(userId);
        await chatApi.sendMessage(conversation.id, message);
      } catch {
        failed.push(connections?.find(c => c.userId === userId)?.userName ?? 'una conexión');
      }
    }
    setSending(false);
    if (failed.length === 0) {
      onShared(selected.size);
    } else {
      setError(`No se pudo enviar a ${failed.join(', ')}. Intentá nuevamente.`);
      setSelected(new Set(connections?.filter(c => failed.includes(c.userName)).map(c => c.userId)));
    }
  }

  return (
    <dialog ref={dialog} className="foros-share-dialog" aria-labelledby="share-title"
      onCancel={event => { event.preventDefault(); if (!sending) onClose(); }}>
      <h2 id="share-title">Compartir comentario</h2>
      <blockquote className="foros-share-dialog__quote">
        <strong>{comment.author.name}</strong>
        <ForumRichText content={comment.body} />
      </blockquote>

      <form className="foros-form" onSubmit={submit}>
        {loadError ? (
          <p className="inline-error-message" role="alert">{loadError}</p>
        ) : connections === null ? (
          <p className="foros-share-dialog__hint">Cargando tus conexiones…</p>
        ) : connections.length === 0 ? (
          <p className="foros-share-dialog__hint">
            Todavía no tenés conexiones. <Link to="/conexiones">Buscá compañeros en Conexiones</Link> para poder compartirles contenido por chat.
          </p>
        ) : (
          <>
            <label className="foros-field">
              <span className="field-label">Enviar por chat a</span>
              <input ref={search} className="foros-input" type="search" placeholder="Buscar entre tus conexiones"
                value={query} disabled={sending} onChange={event => setQuery(event.target.value)} />
            </label>
            <ul className="foros-share-dialog__list" aria-label="Conexiones">
              {visible.map(connection => (
                <li key={connection.userId}>
                  <label>
                    <input type="checkbox" checked={selected.has(connection.userId)} disabled={sending}
                      onChange={() => toggle(connection.userId)} />
                    <span className="foros-share-dialog__avatar" aria-hidden="true">
                      {connection.userName.split(' ').filter(Boolean).slice(0, 2).map(part => part[0]?.toUpperCase()).join('')}
                    </span>
                    {connection.userName}
                  </label>
                </li>
              ))}
              {visible.length === 0 && (
                <li className="foros-share-dialog__hint">
                  {searchTooShort ? MIN_SEARCH_HINT : `Ninguna conexión coincide con “${query}”.`}
                </li>
              )}
            </ul>
            <label className="foros-field">
              <span className="field-label">Mensaje <span className="opcional-tag">Opcional</span></span>
              <textarea className="foros-textarea" rows={2} maxLength={NOTE_LIMIT} value={note} disabled={sending}
                placeholder="Mirá este comentario, te puede servir para el parcial"
                onChange={event => setNote(event.target.value)} />
            </label>
          </>
        )}

        {error && <p className="inline-error-message" role="alert">{error}</p>}

        <div className="foros-form-actions" style={{ gap: 16, flexWrap: 'wrap' }}>
          <button type="button" className="btn btn--secondary" disabled={sending} onClick={onClose}>Cancelar</button>
          <button type="submit" className="button save-plan-btn" disabled={sending || selected.size === 0}>
            {sending ? 'Enviando…' : selected.size > 1 ? `Enviar a ${selected.size}` : 'Enviar'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
