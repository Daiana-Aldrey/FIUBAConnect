import SubjectSelect from '../../components/SubjectSelect';
import { professorSurname } from './professorSurname';
import RatingInput from './RatingInput';
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { periodLabel, type Period, type ReviewSubject, type ReviewSection } from './types';
import { useReviewsResource } from './useReviewsResource';
import './review-form.css';

type SectionPeriod = { sectionId: number; period: Period };
const dimensions = [ ['explanations', 'Explicaciones'], ['workload', 'Exigencia'], ['material', 'Material'], ['organization', 'Organización'] ] as const;

export default function ReviewForm({ onCancel, onPublished }: {
  onCancel: () => void; onPublished: (subjectId: string, sectionId: string) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [subjectId, setSubjectId] = useState('');
  const [sectionId, setSectionId] = useState('');
  const [periodId, setPeriodId] = useState('');
  const subjects = useReviewsResource<ReviewSubject[]>('/api/reviews/subjects');
  const sections = useReviewsResource<ReviewSection[]>(subjectId ? `/api/reviews/subjects/${subjectId}/sections` : null);
  const periods = useReviewsResource<SectionPeriod[]>(sectionId ? `/api/reviews/subjects/${subjectId}/sections/${sectionId}/periods` : null);
  useEffect(() => {
    const modal = dialog.current;
    const previousOverflow = document.body.style.overflow;
    modal?.showModal(); document.body.style.overflow = 'hidden';
    return () => { modal?.close(); document.body.style.overflow = previousOverflow; };
  }, []);
  const [saving, setSaving] = useState(false);
  const inFlight = useRef(false);
  const [error, setError] = useState('');
  const [commentText, setCommentText] = useState('');
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (inFlight.current) return;
    const data = new FormData(event.currentTarget);
    const comment = String(data.get('comment') ?? '').trim();
    const selected = Number(data.get('period'));
    if (!periods.data?.some(period => period.sectionId === selected)) {
      setError('Seleccioná un período de cursada disponible.'); return;
    }
    inFlight.current = true; setSaving(true); setError('');
    try {
      const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/);
      const response = await fetch('/api/reviews', {
        method: 'POST', credentials: 'include',
        headers: { 'Content-Type': 'application/json', ...(match ? { 'X-XSRF-TOKEN': decodeURIComponent(match[1]) } : {}) },
        body: JSON.stringify({ subjectId: Number(subjectId), sectionId: selected,
          rating: Number(data.get('rating')), comment,
          ...Object.fromEntries(dimensions.map(([key]) => [key, data.get(key) ? Number(data.get(key)) : null])),
        }),
      });
      if (!response.ok) {
        const messages: Record<number, string> = {
          400: 'Revisá el período, el comentario y las valoraciones (de 1 a 5).',
          401: 'Tu sesión venció. Volvé a iniciar sesión.',
          403: 'No pudimos autorizar la publicación. Recargá la página e iniciá sesión nuevamente si es necesario.',
          409: 'Ya publicaste una review para esta comisión y período, podes editarla',
        };
        throw new Error(messages[response.status] ?? 'No pudimos publicar la review. Intentá nuevamente.');
      }
      onPublished(subjectId, sectionId);
    } catch (cause) {
      setError(cause instanceof TypeError ? 'No pudimos conectarnos. Revisá tu conexión e intentá nuevamente.' : cause instanceof Error ? cause.message : 'No pudimos publicar la review.');
    } finally { inFlight.current = false; setSaving(false); }
  }
  const catalogError = subjects.error || sections.error || periods.error;
  function retryCatalog() {
    if (subjects.error) subjects.retry(); else if (sections.error) sections.retry(); else periods.retry();
  }
  return <dialog ref={dialog} className="review-dialog" aria-labelledby="review-compose-title" onCancel={event => {
    event.preventDefault(); if (!inFlight.current) onCancel();
  }}>
    <div className="review-dialog-heading">
      <div><p className="reviews-eyebrow">Tu experiencia suma</p><h2 id="review-compose-title">Agregar una review</h2><p>Ayudá a otros estudiantes a elegir dónde cursar.</p></div>
      <button type="button" className="review-close" aria-label="Cerrar formulario" disabled={saving} onClick={onCancel}>×</button>
    </div>
    <form onSubmit={submit} className="review-compose">
      <fieldset disabled={saving} className="review-form-body">
        <legend className="review-sr-only">Datos de tu experiencia</legend>
        <section className="review-form-section" aria-labelledby="review-course-title">
          <h3 id="review-course-title">¿Dónde cursaste?</h3>
          <div>
            <label htmlFor="review-form-subject">Materia <span className="review-required">Obligatorio</span></label>
            <SubjectSelect id="review-form-subject" required value={subjectId} subjects={(subjects.data ?? []).map(subject => ({ id: String(subject.id), name: subject.name, detail: `${subject.code} · ${subject.career} · ${subject.plan}` }))}
              placeholder={subjects.loading ? 'Cargando materias…' : 'Seleccioná una materia'}
              disabled={saving || subjects.loading || !subjects.data?.length} onChange={value => {
                setSubjectId(value); setSectionId(''); setPeriodId(''); setError('');
              }} />
          </div>
          <div className="review-compose-grid">
            <label>Comisión <span className="review-required">Obligatorio</span>
              <select required value={sectionId} disabled={!subjectId || sections.loading || !sections.data?.length} onChange={event => {
                setSectionId(event.target.value); setPeriodId(''); setError('');
              }}><option value="">{sections.loading ? 'Cargando comisiones…' : 'Seleccioná una comisión'}</option>
                {sections.data?.map(item => <option key={item.id} value={item.id}>Comisión {item.code} {professorSurname(item.professors)}</option>)}
              </select>
            </label>
            <label>Período de cursada <span className="review-required">Obligatorio</span>
              <select name="period" required value={periodId} disabled={!sectionId || periods.loading || !periods.data?.length} onChange={event => setPeriodId(event.target.value)}>
                <option value="">{periods.loading ? 'Cargando períodos…' : 'Seleccioná el período'}</option>
                {periods.data?.map(item => <option key={item.sectionId} value={item.sectionId}>{periodLabel(item.period)}</option>)}
              </select>
            </label>
          </div>
          {!subjects.loading && !subjects.error && subjects.data?.length === 0 && <p>No hay materias disponibles.</p>}
          {subjectId && !sections.loading && !sections.error && sections.data?.length === 0 && <p>No hay comisiones registradas para esta materia.</p>}
          {sectionId && !periods.loading && !periods.error && periods.data?.length === 0 && <p>No hay períodos de cursada disponibles para esta comisión.</p>}
        </section>
        <section className="review-form-section" aria-labelledby="review-rating-title">
          <h3 id="review-rating-title">¿Cómo fue tu experiencia?</h3>
          <div className="review-general-rating"><RatingInput name="rating" label="Valoración general" required /></div>
          <div className="review-compose-grid review-dimension-grid">
            {dimensions.map(([key,label]) => <RatingInput key={key} name={key} label={label} />)}
          </div>
        </section>
        <section className="review-form-section">
          <label>Tu experiencia en palabras <span className="review-optional">Opcional</span>
            <textarea name="comment" value={commentText} onChange={event => setCommentText(event.target.value)} maxLength={3000} rows={4} placeholder="¿Qué te habría gustado saber antes de cursar?" aria-describedby="review-comment-help review-comment-count" />
          </label>
          <div className="review-comment-meta">
            <span id="review-comment-count" className="review-comment-count" aria-live="polite" aria-atomic="true">{commentText.length}/3000 caracteres</span>
          </div>
          <p className="review-publishing-note">Se publicará con tu nombre e inicial del apellido. Las reviews son opiniones de estudiantes, no información oficial.</p>
        </section>
      </fieldset>
      {catalogError && <div role="alert" className="review-form-error"><p>{catalogError}</p><button type="button" onClick={retryCatalog} disabled={saving}>Reintentar</button></div>}
      {error && <p role="alert" className="review-form-error">{error}</p>}
      <footer className="review-compose-footer">
        <div className="review-compose-actions"><button type="button" disabled={saving} onClick={onCancel}>Cancelar</button>
          <button className="review-primary" type="submit" disabled={saving || !periodId || !!catalogError}>{saving ? 'Publicando…' : 'Publicar review'}</button>
        </div>
      </footer>
    </form>
  </dialog>;
}
