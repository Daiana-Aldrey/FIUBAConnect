import { useState } from 'react';

export default function RatingInput({ name, label, required = false, initialValue = 0 }: { name: string; label: string; required?: boolean; initialValue?: number }) {
  const [value, setValue] = useState(initialValue);
  return <fieldset className="review-rating-input">
    <legend>
      <span className="field-label">
        {label}
        {required ? (
          !value && <span className="required-tag">Obligatorio</span>
        ) : (
          !value && <span className="opcional-tag">Opcional</span>
        )}
      </span>
    </legend>
    <div className="review-rating-controls">
      <div className="review-star-options">{[1,2,3,4,5].map(score => <label key={score} className={score <= value ? 'is-selected' : ''}>
        <input type="radio" name={name} value={score} checked={value === score} required={required} onChange={() => setValue(score)} aria-label={`${label}: ${score} de 5`} />
        <span aria-hidden="true">★</span>
      </label>)}</div>
      <span className="review-rating-value" aria-live="polite">{value ? `${value}/5` : 'Sin valorar'}</span>
      {!required && value > 0 && <button type="button" className="review-clear-rating" onClick={() => setValue(0)} aria-label={`Quitar valoración de ${label}`}>Quitar</button>}
    </div>
  </fieldset>;
}
