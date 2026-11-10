import { ChevronDownIcon } from '../Icons';
import { useState, type FormEvent } from 'react';
import { readCsrfToken } from '../../api/csrf';
import { useModalDialog } from '../../hooks/useModalDialog';

export type ReportTarget = { kind: 'posts' | 'comments'; id: number };

const DESCRIPTION_LIMIT = 300;

const reasons = [
  ['OFFENSIVE_CONTENT', 'Contenido ofensivo'],
  ['SPAM', 'Spam'],
  ['OFF_TOPIC', 'Contenido fuera de tema'],
  ['MISLEADING_INFORMATION', 'Información engañosa'],
  ['OTHER', 'Otro'],
];

export default function ReportContent({ target, onClose, onReported }: {
  target: ReportTarget;
  onClose: () => void;
  onReported: () => void;
}) {
  const dialog = useModalDialog();
  const [reason, setReason] = useState('');
  const [description, setDescription] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending || !reason) return;
    setSending(true);
    setError('');

    try {
      const token = readCsrfToken();
      const response = await fetch(`/api/forums/${target.kind}/${target.id}/reports`, {
        method: 'POST',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
        },
        body: JSON.stringify({ reason, description }),
      });

      if (response.ok) {
        onReported();
      } else {
        setError(response.status === 409
          ? 'Ya reportaste este contenido por el mismo motivo.'
          : 'No se pudo enviar el reporte. Intentá nuevamente.');
      }
    } catch {
      setError('No se pudo conectar. Intentá nuevamente.');
    } finally {
      setSending(false);
    }
  }

  return (
    <dialog ref={dialog} aria-labelledby="report-title"
      onCancel={event => { event.preventDefault(); if (!sending) onClose(); }}
      style={{ width: 'min(440px, calc(100vw - 32px))', padding: 24, borderRadius: 12 }}>
      <h2 id="report-title">{target.kind === 'posts' ? 'Reportar publicación' : 'Reportar comentario'}</h2>
      <form className="foros-form" onSubmit={submit}>
        <label className="foros-field">
          <span className="field-label">Motivo {!reason && <span className="required-tag">Obligatorio</span>}</span>
          <span className="foros-select-wrapper">
            <select className="foros-select" required value={reason} disabled={sending}
              onChange={event => { setReason(event.target.value); setError(''); }}>
              <option value="">Seleccioná un motivo</option>
              {reasons.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </select>
            <span className="foros-select-icon" aria-hidden="true">
              <ChevronDownIcon size={16} />
            </span>
          </span>
        </label>
        <label className="foros-field">
          <span className="field-label">Descripción {!description.trim() && <span className="opcional-tag">Opcional</span>}</span>
          <textarea className="foros-textarea" rows={3} maxLength={DESCRIPTION_LIMIT}
            value={description} disabled={sending}
            onChange={event => setDescription(event.target.value)} />
          <small>
            {description.length}/{DESCRIPTION_LIMIT} caracteres
            <strong role="status">
              {description.length === DESCRIPTION_LIMIT ? ' · Llegaste al límite.' : ''}
            </strong>
          </small>
        </label>
        {error && <p className="inline-error-message" role="alert">{error}</p>}
        <div className="foros-form-actions" style={{ gap: 16, flexWrap: 'wrap' }}>
          <button type="button" className="btn btn--secondary" disabled={sending} onClick={onClose}>Cancelar</button>
          <button type="submit" className="button save-plan-btn" disabled={sending || !reason}>
            {sending ? 'Enviando…' : 'Enviar reporte'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
