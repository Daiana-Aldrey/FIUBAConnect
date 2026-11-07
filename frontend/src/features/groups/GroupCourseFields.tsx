import SubjectSelect from '../../components/SubjectSelect';
import { useApiResource } from '../../hooks/useApiResource';
import { professorSurname } from '../reviews/professorSurname';
import { periodLabel, type ReviewSubject, type ReviewSection } from '../reviews/types';

export function ResourceNotice({ resource }: { resource: { loading: boolean; error: string; retry: () => void } }) {
  if (resource.error) return <p role="alert">{resource.error} <button onClick={resource.retry}>Reintentar</button></p>;
  return resource.loading ? <p role="status">Cargando…</p> : null;
}

export default function GroupCourseFields({ id, subjectId, sectionId, disabled, onChange }: {
  id: string; subjectId: string; sectionId: string; disabled: boolean; onChange: (subject: string, section: string) => void;
}) {
  const subjects = useApiResource<ReviewSubject[]>('/api/reviews/subjects');
  const sections = useApiResource<ReviewSection[]>(subjectId ? `/api/reviews/subjects/${subjectId}/sections` : null);
  return <div className="wg-filters">
      <div><label htmlFor={`${id}-subject`}>Materia</label><SubjectSelect id={`${id}-subject`} value={subjectId}
        subjects={(subjects.data ?? []).map(s => ({ id: String(s.id), name: s.name, detail: `${s.code} · ${s.career} · ${s.plan}` }))}
        disabled={disabled || !subjects.data?.length} onChange={id => onChange(id, '')} />
        <ResourceNotice resource={subjects} />{subjects.data?.length === 0 && <p>No hay materias disponibles.</p>}</div>
      <div><label htmlFor={`${id}-section`}>Cátedra / comisión</label>
        <select id={`${id}-section`} value={sectionId} disabled={disabled || !sections.data?.length}
          onChange={e => onChange(subjectId, e.target.value)}>
          <option value="">Seleccioná una comisión</option>
          {sections.data?.map(s => <option value={s.id} key={s.id}>Comisión {s.code} {professorSurname(s.professors)} · {periodLabel(s.period)}</option>)}
        </select><ResourceNotice resource={sections} />{sections.data?.length === 0 && <p>Esta materia no tiene comisiones registradas.</p>}</div>
    </div>;
}
