import { useEffect, useRef, useState, type FormEvent } from 'react';
import RatingInput from './RatingInput';
import { periodLabel, type Review } from './types';
import './review-form.css';
import './edit-review.css';

const dimensions = [['explanations', 'Explicaciones'], ['workload', 'Exigencia'], ['material', 'Material'], ['organization', 'Organización']] as const;

export default function EditReviewForm({ review, subjectName, sectionCode, onCancel, onSaved }: {
  review: Review; subjectName: string; sectionCode: string; onCancel: () => void; onSaved: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const inFlight = useRef(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [comment, setComment] = useState(review.comment ?? '');
  useEffect(() => {
    const modal = dialog.current;
    const previousOverflow = document.body.style.overflow;
    modal?.showModal(); document.body.style.overflow = 'hidden';
    return () => { modal?.close(); document.body.style.overflow = previousOverflow; };
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (inFlight.current) return;
    const form = new FormData(event.currentTarget);
    inFlight.current = true; setSaving(true); setError('');
    try {
      const token = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/);
      const response = await fetch(`/api/reviews/${review.id}`, {
        method: 'PUT', credentials: 'include',
        headers: { 'Content-Type': 'application/json', ...(token ? { 'X-XSRF-TOKEN': decodeURIComponent(token[1]) } : {}) },
        body: JSON.stringify({ rating: Number(form.get('rating')), comment: comment.trim(),
          ...Object.fromEntries(dimensions.map(([key]) => [key, form.get(key) ? Number(form.get(key)) : null])),
        }),
      });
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
        <section className="review-form-section" aria-labelledby="edit-review-rating-title">
          <h3 id="edit-review-rating-title">Tus valoraciones</h3>
          <div className="review-general-rating"><RatingInput name="rating" label="Valoración general" required initialValue={review.rating} /></div>
          <div className="review-compose-grid review-dimension-grid">{dimensions.map(([key,label]) =>
            <RatingInput key={key} name={key} label={label} initialValue={review[key] ?? 0} />)}
          </div>
          <p className="reviews-muted">En exigencia, 1 indica baja y 5 alta; no es una valoración de calidad.</p>
        </section>
        <section className="review-form-section">
          <label>Tu experiencia en palabras <span className="review-optional">Opcional</span>
            <textarea name="comment" value={comment} onChange={event => setComment(event.target.value)} maxLength={3000} rows={4} aria-describedby="edit-review-count" />
          </label>
          <div className="review-comment-meta"><span id="edit-review-count" className="review-comment-count review-edit-count" aria-live="polite" aria-atomic="true">{comment.length}/3000 caracteres</span></div>
        </section>
      </fieldset>
      {error && <p role="alert" className="review-form-error">{error}</p>}
      <footer className="review-compose-footer"><div className="review-compose-actions">
        <button type="button" disabled={saving} onClick={onCancel}>Cancelar</button>
        <button type="submit" className="review-primary" disabled={saving}>{saving ? 'Guardando…' : 'Guardar cambios'}</button>
      </div></footer>
    </form>
  </dialog>;
}
