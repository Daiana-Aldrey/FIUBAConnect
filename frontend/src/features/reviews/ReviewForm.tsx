import { publishReview } from '../../api/reviews';
import { ReviewRatingFields, ReviewCommentField } from './ReviewFields';
import { readReviewValues } from './reviewFormValues';
import { useModalDialog } from '../../hooks/useModalDialog';
import SubjectSelect from '../../components/SubjectSelect';
import { professorSurname } from './professorSurname';
import { useRef, useState, type FormEvent } from 'react';
import { periodLabel, type Period, type ReviewSubject, type ReviewSection } from './types';
import { useReviewsResource } from './useReviewsResource';
import './review-form.css';

type SectionPeriod = { sectionId: number; period: Period };

export default function ReviewForm({
  initialSubjectId = '',
  initialSectionId = '',
  onCancel,
  onPublished,
}: {
  initialSubjectId?: string;
  initialSectionId?: string;
  onCancel: () => void;
  onPublished: (subjectId: string, sectionId: string) => void;
}) {
  const dialog = useModalDialog();
  const [subjectId, setSubjectId] = useState(initialSubjectId);
  const [sectionId, setSectionId] = useState(initialSubjectId ? initialSectionId : '');
  const [periodId, setPeriodId] = useState('');
  const subjects = useReviewsResource<ReviewSubject[]>('/api/reviews/subjects');
  const sections = useReviewsResource<ReviewSection[]>(subjectId ? `/api/reviews/subjects/${subjectId}/sections` : null);
  const periods = useReviewsResource<SectionPeriod[]>(sectionId ? `/api/reviews/subjects/${subjectId}/sections/${sectionId}/periods` : null);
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
      const response = await publishReview({ subjectId: Number(subjectId), sectionId: selected, ...readReviewValues(data, comment) });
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
            <label htmlFor="review-form-subject">
              <span className="field-label">Materia {!subjectId && <span className="required-tag">Obligatorio</span>}</span>
            </label>
            <SubjectSelect id="review-form-subject" required value={subjectId} subjects={(subjects.data ?? []).map(subject => ({ id: String(subject.id), name: subject.name, detail: `${subject.code} · ${subject.career} · ${subject.plan}` }))}
              placeholder={subjects.loading ? 'Cargando materias…' : 'Seleccioná una materia'}
              disabled={saving || subjects.loading || !subjects.data?.length} onChange={value => {
                setSubjectId(value); setSectionId(''); setPeriodId(''); setError('');
              }} />
          </div>
          <div className="review-compose-grid">
            <label>
              <span className="field-label">Comisión {!sectionId && <span className="required-tag">Obligatorio</span>}</span>
              <select required value={sectionId} disabled={!subjectId || sections.loading || !sections.data?.length} onChange={event => {
                setSectionId(event.target.value); setPeriodId(''); setError('');
              }}><option value="">{sections.loading ? 'Cargando comisiones…' : 'Seleccioná una comisión'}</option>
                {sections.data?.map(item => <option key={item.id} value={item.id}>Comisión {item.code} {professorSurname(item.professors)}</option>)}
              </select>
            </label>
            <label>
              <span className="field-label">Período de cursada {!periodId && <span className="required-tag">Obligatorio</span>}</span>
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
        <ReviewRatingFields id="review-rating-title" title="¿Cómo fue tu experiencia?" />
        <ReviewCommentField countId="review-comment-count" value={commentText} onChange={setCommentText}
          placeholder="¿Qué te habría gustado saber antes de cursar?" publishingNote />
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
