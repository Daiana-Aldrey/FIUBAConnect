import { deleteReview } from '../../api/reviews';
import { useModalDialog } from '../../hooks/useModalDialog';
import { useRef, useState } from 'react';
import { periodLabel, type Review } from './types';
import './review-form.css';
import './delete-review.css';

export default function DeleteReviewDialog({ review, subjectName, sectionCode, onCancel, onDeleted }: {
  review: Review; subjectName: string; sectionCode: string; onCancel: () => void; onDeleted: () => void;
}) {
  const cancel = useRef<HTMLButtonElement>(null);
  const dialog = useModalDialog(cancel);
  const inFlight = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  async function remove() {
    if (inFlight.current) return;
    inFlight.current = true; setBusy(true); setError('');
    try {
      const response = await deleteReview(review.id);
      if (!response.ok) {
        const messages: Record<number, string> = {
          401: 'Tu sesión venció. Volvé a iniciar sesión.',
          403: 'No pudimos autorizar la eliminación. Recargá la página e iniciá sesión nuevamente si es necesario.',
          404: 'La review ya no existe o no pertenece a tu usuario. Cerrá esta ventana y recargá la lista.',
        };
        throw new Error(messages[response.status] ?? 'No pudimos eliminar la review. Intentá nuevamente.');
      }
      onDeleted();
    } catch (cause) {
      setError(cause instanceof TypeError ? 'No pudimos conectarnos. Revisá tu conexión e intentá nuevamente.' : cause instanceof Error ? cause.message : 'No pudimos eliminar la review.');
    } finally { inFlight.current = false; setBusy(false); }
  }
  return <dialog ref={dialog} className="review-dialog review-delete-dialog" aria-labelledby="delete-review-title" aria-describedby="delete-review-description" onCancel={event => {
    event.preventDefault(); if (!inFlight.current) onCancel();
  }}>
    <div className="review-dialog-heading"><div><p className="reviews-eyebrow">Tu review</p><h2 id="delete-review-title">¿Eliminar esta review?</h2><p>{subjectName}</p></div></div>
    <div className="review-delete-content">
      <strong>Comisión {sectionCode} · {periodLabel(review.period)}</strong>
      <p id="delete-review-description">Se eliminarán tu comentario y tus valoraciones. Esta acción no se puede deshacer.</p>
      <p className="reviews-muted">Después vas a poder publicar otra review para esta cursada.</p>
    </div>
    {error && <p role="alert" className="review-form-error">{error}</p>}
    <footer className="review-compose-footer"><div className="review-compose-actions">
      <button ref={cancel} type="button" disabled={busy} onClick={onCancel}>Cancelar</button>
      <button type="button" className="review-delete-confirm" disabled={busy} onClick={remove}>{busy ? 'Eliminando…' : 'Eliminar review'}</button>
    </div></footer>
  </dialog>;
}
