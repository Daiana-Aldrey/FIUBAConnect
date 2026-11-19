import { useEffect, useRef } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import SubjectSelect from '../../components/SubjectSelect';
import { useApiResource } from '../../hooks/useApiResource';
import { findMatchingSubject } from '../../utils/subjectQueryMatch';
import { professorSurname } from '../reviews/professorSurname';
import { periodLabel, type ReviewSubject, type ReviewSection } from '../reviews/types';

export function ResourceNotice({ resource }: { resource: { loading: boolean; error: string; retry: () => void } }) {
  if (resource.error) {
    return (
      <p className="wg-resource-notice wg-resource-notice--error" role="alert">
        <span>{resource.error}</span>
        <button type="button" className="wg-button wg-button--small" onClick={resource.retry}>Reintentar</button>
      </p>
    );
  }
  return resource.loading ? <p className="wg-resource-notice" role="status">Cargando…</p> : null;
}

export default function GroupCourseFields({ id, subjectId, sectionId, disabled, required = false, onChange }: {
  id: string; subjectId: string; sectionId: string; disabled: boolean; required?: boolean; onChange: (subject: string, section: string) => void;
}) {
  const [searchParams] = useSearchParams();
  const searchKey = searchParams.toString();
  const appliedKeyRef = useRef<string | null>(null);
  const subjects = useApiResource<ReviewSubject[]>('/api/work-groups/subjects');
  const sections = useApiResource<ReviewSection[]>(subjectId ? `/api/reviews/subjects/${subjectId}/sections` : null);
  useEffect(() => {
    if (subjectId || !subjects.data?.length || appliedKeyRef.current === searchKey) return;
    const match = findMatchingSubject(subjects.data, searchParams);
    appliedKeyRef.current = searchKey;
    if (match) {
      onChange(String(match.id), '');
    }
  }, [subjects.data, subjectId, searchKey, searchParams, onChange]);
  return <div className="wg-filters">
      <div>
        <label htmlFor={`${id}-subject`}>
          <span className="field-label">
            Materia {required && !subjectId && <span className="required-tag">Obligatorio</span>}
          </span>
        </label>
        <SubjectSelect id={`${id}-subject`} value={subjectId}
          placeholder={subjects.data?.length ? 'Seleccioná una materia en curso' : 'Sin materias en curso'}
          subjects={(subjects.data ?? []).map(s => ({ id: String(s.id), name: s.name, detail: `${s.code} · ${s.career} · ${s.plan}` }))}
          disabled={disabled || !subjects.data?.length} onChange={id => onChange(id, '')} />
        <ResourceNotice resource={subjects} />
        {subjects.data?.length === 0 && (
          <p className="wg-resource-notice">
            <span>
              Solo aparecen materias marcadas como &quot;Cursando&quot; en{' '}
              <Link to="/situacion-academica">Situación académica</Link>.
            </span>
          </p>
        )}
      </div>
      <div>
        <label htmlFor={`${id}-section`}>
          <span className="field-label">
            Cátedra / comisión {required && !sectionId && <span className="required-tag">Obligatorio</span>}
          </span>
        </label>
        <select id={`${id}-section`} value={sectionId} disabled={disabled || !sections.data?.length}
          onChange={e => onChange(subjectId, e.target.value)}>
          <option value="">Seleccioná una comisión</option>
          {sections.data?.map(s => <option value={s.id} key={s.id}>Comisión {s.code} {professorSurname(s.professors)} · {periodLabel(s.period)}</option>)}
        </select><ResourceNotice resource={sections} />{sections.data?.length === 0 && <p>Esta materia no tiene comisiones registradas.</p>}
      </div>
    </div>;
}
