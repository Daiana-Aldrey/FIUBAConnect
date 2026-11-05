import { updateReview } from '../../api/reviews';
import { ReviewRatingFields, ReviewCommentField } from './ReviewFields';
import { readReviewValues } from './reviewFormValues';
import { useModalDialog } from '../../hooks/useModalDialog';
import { useRef, useState, type FormEvent } from 'react';
import { periodLabel, type Review } from './types';
import './review-form.css';
import './edit-review.css';

export default function EditReviewForm({ review, subjectName, sectionCode, onCancel, onSaved }: {
  review: Review; subjectName: string; sectionCode: string; onCancel: () => void; onSaved: () => void;
}) {
  const dialog = useModalDialog();
  const inFlight = useRef(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [comment, setComment] = useState(review.comment ?? '');

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (inFlight.current) return;
    const form = new FormData(event.currentTarget);
    inFlight.current = true; setSaving(true); setError('');
    try {
      const response = await updateReview(review.id, readReviewValues(form, comment));
      if (!response.ok) {
        const messages: Record<number, string> = {
          400: 'Revisá las valoraciones y el límite de 3000 caracteres.',
          401: 'Tu sesión venció. Volvé a iniciar sesión.',
          403: 'No pudimos autorizar la edición. Recargá la página e iniciá sesión nuevamente si es necesario.',
          404: 'Esta review ya no está disponible para editar con tu usuario.',
        };
        throw new Error(messages[response.status] ?? 'No pudimos guardar los cambios. Intentá nuevamente.');
      }
      onSaved();
    } catch (cause) {
      setError(cause instanceof TypeError ? 'No pudimos conectarnos. Tus cambios siguen acá; intentá nuevamente.' : cause instanceof Error ? cause.message : 'No pudimos guardar los cambios.');
    } finally { inFlight.current = false; setSaving(false); }
  }

  return <dialog ref={dialog} className="review-dialog" aria-labelledby="edit-review-title" onCancel={event => {
    event.preventDefault(); if (!inFlight.current) onCancel();
  }}>
    <div className="review-dialog-heading">
      <div><p className="reviews-eyebrow">Tu experiencia</p><h2 id="edit-review-title">Editar tu review</h2><p>Actualizá tus valoraciones o tu comentario.</p></div>
      <button type="button" className="review-close" aria-label="Cerrar edición" disabled={saving} onClick={onCancel}>×</button>
    </div>
    <form className="review-compose" onSubmit={submit}>
      <fieldset className="review-form-body" disabled={saving}>
        <legend className="review-sr-only">Editar tu experiencia</legend>
        <section className="review-form-section review-edit-context" aria-label="Cursada de la review">
          <strong>{subjectName}</strong><span>Comisión {sectionCode} · {periodLabel(review.period)}</span>
        </section>
        <ReviewRatingFields id="edit-review-rating-title" title="Tus valoraciones" review={review} explainWorkload />
        <ReviewCommentField countId="edit-review-count" value={comment} onChange={setComment} countClassName="review-edit-count" />
      </fieldset>
      {error && <p role="alert" className="review-form-error">{error}</p>}
      <footer className="review-compose-footer"><div className="review-compose-actions">
        <button type="button" disabled={saving} onClick={onCancel}>Cancelar</button>
        <button type="submit" className="review-primary" disabled={saving}>{saving ? 'Guardando…' : 'Guardar cambios'}</button>
      </div></footer>
    </form>
  </dialog>;
}
