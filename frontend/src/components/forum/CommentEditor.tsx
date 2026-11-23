import { useState, type FormEvent } from 'react';
import ForumRichEditor from './ForumRichEditor';

const BODY_LIMIT = 4000;

export default function CommentEditor({ initialBody, onSave, onCancel }: {
  initialBody: string;
  onSave: (body: string) => Promise<void>;
  onCancel: () => void;
}) {
  const [body, setBody] = useState(initialBody);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (saving) return;
    if (!body.trim()) { setError('El comentario no puede estar vacío.'); return; }
    setSaving(true);
    setError('');
    try {
      await onSave(body.trim());
    } catch {
      setError('No se pudo guardar el comentario. Intentá nuevamente.');
      setSaving(false);
    }
  }

  return (
    <form className="foros-comment-editor" onSubmit={submit}>
      <ForumRichEditor
        compact
        autoFocus
        rows={3}
        maxLength={BODY_LIMIT}
        ariaLabel="Editar comentario"
        value={body}
        disabled={saving}
        onChange={setBody}
        onKeyDown={event => { if (event.key === 'Escape') onCancel(); }}
      />
      <small>{body.length}/{BODY_LIMIT} caracteres<strong role="status">{body.length === BODY_LIMIT ? ' · Llegaste al límite.' : ''}</strong></small>
      {error && <p className="inline-error-message" role="alert">{error}</p>}
      <div className="foros-comment-editor__actions">
        <button type="button" className="btn btn--secondary" disabled={saving} onClick={onCancel}>Cancelar</button>
        <button type="submit" className="button" disabled={saving || body.trim() === initialBody.trim()}>
          {saving ? 'Guardando…' : 'Guardar'}
        </button>
      </div>
    </form>
  );
}
