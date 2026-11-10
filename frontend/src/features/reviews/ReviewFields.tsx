import RatingInput from './RatingInput';
import { reviewDimensions } from './reviewFormValues';
import type { Review } from './types';

export function ReviewRatingFields({ id, title, review, explainWorkload = false }: {
  id: string; title: string; review?: Review; explainWorkload?: boolean;
}) {
  return <section className="review-form-section" aria-labelledby={id}>
    <h3 id={id}>{title}</h3>
    <div className="review-general-rating"><RatingInput name="rating" label="Valoración general" required initialValue={review?.rating} /></div>
    <div className="review-compose-grid review-dimension-grid">
      {reviewDimensions.map(([key, label]) => <RatingInput key={key} name={key} label={label} initialValue={review?.[key] ?? 0} />)}
    </div>
    {explainWorkload && <p className="reviews-muted">En exigencia, 1 indica baja y 5 alta; no es una valoración de calidad.</p>}
  </section>;
}

export function ReviewCommentField({ countId, value, onChange, placeholder, publishingNote = false, countClassName = '' }: {
  countId: string; value: string; onChange: (value: string) => void; placeholder?: string;
  publishingNote?: boolean; countClassName?: string;
}) {
  return <section className="review-form-section">
    <label>
      <span className="field-label">Tu experiencia en palabras {!value.trim() && <span className="opcional-tag">Opcional</span>}</span>
      <textarea name="comment" value={value} onChange={event => onChange(event.target.value)} maxLength={3000} rows={4} placeholder={placeholder} aria-describedby={countId} />
    </label>
    <div className="review-comment-meta"><span id={countId} className={`review-comment-count ${countClassName}`.trim()} aria-live="polite" aria-atomic="true">{value.length}/3000 caracteres</span></div>
    {publishingNote && <p className="review-publishing-note">Se publicará con tu nombre e inicial del apellido. Las reviews son opiniones de estudiantes, no información oficial.</p>}
  </section>;
}
