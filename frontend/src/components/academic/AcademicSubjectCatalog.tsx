import { useState } from 'react';
import type { AcademicSubject } from '../../api/academic';

export type PersonalStatus =
  | 'NOT_TAKEN'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'RETAKEN'
  | 'APPROVED';

export interface SubjectDraft {
  state: PersonalStatus;
  grade: number | null;
  date: string | null;
  retaken: boolean;
}

interface Props {
  subjects: AcademicSubject[];
  draft: Record<string, SubjectDraft>;
  invalidCode: string | null;
  disabled: boolean;
  today: string;
  onChange: (
    code: string,
    state: PersonalStatus,
    changes?: Partial<SubjectDraft>
  ) => void;
}

const categoryOrder = [
  'CBC',
  'Materias Obligatorias',
  'Materias Electivas',
  'Trabajo Integrador Final',
];

// Para buscar sin importar mayúsculas ni acentos
const plain = (text: string) =>
  text.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLocaleLowerCase('es-AR');

const names: Record<PersonalStatus, string> = {
  NOT_TAKEN: 'Pendiente',
  IN_PROGRESS: 'Cursando',
  COMPLETED: 'Final pendiente',
  RETAKEN: 'Recursada',
  APPROVED: 'Aprobada',
};

export default function AcademicSubjectCatalog({
  subjects,
  draft,
  invalidCode,
  disabled,
  today,
  onChange,
}: Props) {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState('all');
  const [filter, setFilter] = useState('all');

  const categories = [
    ...new Set(subjects.map(subject => subject.category)),
  ].sort(
    (a, b) =>
      categoryOrder.indexOf(a) -
      categoryOrder.indexOf(b)
  );

  const approvedCodes = new Set(
    Object.entries(draft)
      .filter(([, item]) => item.state === 'APPROVED')
      .map(([code]) => code)
  );

  const cbcCodes = subjects
    .filter(subject => subject.cbc)
    .map(subject => subject.code);

  const totalCredits = subjects.reduce(
    (sum, subject) =>
      sum + (approvedCodes.has(subject.code) ? subject.credits : 0),
    0
  );

  function requirements(subject: AcademicSubject): string[] {
    const pending = subject.prerequisites
      .filter(item => !approvedCodes.has(item.code))
      .map(item => item.name);

    const missing: string[] = [];

    if (pending.length) {
      missing.push(`Correlativas pendientes: ${pending.join(', ')}`);
    }

    if (
      subject.requiresCbc &&
      (!cbcCodes.length ||
        cbcCodes.some(code => !approvedCodes.has(code)))
    ) {
      missing.push('CBC incompleto');
    }

    const credits = totalCredits -
      (approvedCodes.has(subject.code) ? subject.credits : 0);

    if (credits < subject.minCredits) {
      missing.push(`Requiere ${subject.minCredits} créditos previos`);
    }

    return missing;
  }

  const shown = subjects.filter(subject => {
    const state = draft[subject.code]?.state ?? 'NOT_TAKEN';

    const display =
      state !== 'NOT_TAKEN'
        ? state
        : requirements(subject).length === 0
          ? 'ELIGIBLE'
          : 'BLOCKED';

    const matchesSearch = plain(subject.name)
      .includes(plain(search.trim()));

    return (
      matchesSearch &&
      (category === 'all' || subject.category === category) &&
      (filter === 'all' || display === filter)
    );
  });

  const noneEligible =
    subjects.some(subject => !draft[subject.code] && requirements(subject).length > 0) &&
    !subjects.some(subject => !draft[subject.code] && requirements(subject).length === 0);

  return (
    <section className="home-panel personal-form academic-panel academic-catalog">
      <h2>Materias del plan</h2>

      <p>
        Elegí el estado de cada materia. Los cambios se guardan
        automáticamente.
      </p>

      <div className="academic-filters">
        <label className="academic-field">
          Buscar materia
          <input
            type="search"
            value={search}
            placeholder="Nombre de la materia"
            onChange={event => setSearch(event.target.value)}
          />
        </label>

        <label className="academic-field">
          Categoría
          <select
            value={category}
            onChange={event => setCategory(event.target.value)}
          >
            <option value="all">Todas</option>

            {categories.map(item => (
              <option key={item} value={item}>
                {item}
              </option>
            ))}
          </select>
        </label>

        <label className="academic-field">
          Estado
          <select
            value={filter}
            onChange={event => setFilter(event.target.value)}
          >
            <option value="all">Todos</option>
            <option value="APPROVED">Aprobadas</option>
            <option value="IN_PROGRESS">Cursando</option>
            <option value="COMPLETED">Final pendiente</option>
            <option value="RETAKEN">Recursadas</option>
            <option value="ELIGIBLE">Habilitadas</option>
            <option value="BLOCKED">Bloqueadas</option>
          </select>
        </label>
      </div>

      {noneEligible && (
        <p className="academic-empty-eligible">
          No posees materias habilitadas para cursar porque no tenés sus
          correlativas aprobadas.
        </p>
      )}

      <p role="status">
        Mostrando {shown.length} de {subjects.length} materias.
      </p>

      {categories.map(group => {
        const items = shown
          .filter(subject => subject.category === group)
          .sort((a, b) =>
            a.name.localeCompare(b.name, 'es-AR')
          );

        if (!items.length) return null;

        return (
          <section key={group} className="academic-category">
            <h3>
              {group} ({items.length})
            </h3>

            <div className="academic-subject-grid">
              {items.map(subject => {
                const entry = draft[subject.code];
                const state = entry?.state ?? 'NOT_TAKEN';

                const blockers = requirements(subject);
                const eligible = state === 'NOT_TAKEN' && !blockers.length;
                const blocked = state === 'NOT_TAKEN' && blockers.length > 0;

                const tag = eligible
                  ? 'Habilitada'
                  : blocked
                    ? 'Bloqueada'
                    : names[state];

                const tagStyle = eligible
                  ? 'eligible'
                  : blocked
                    ? 'blocked'
                    : state.toLowerCase();

                return (
                  <article
                    id={`academic-subject-${subject.code}`}
                    className={`academic-subject${
                      invalidCode === subject.code
                        ? ' academic-subject--invalid'
                        : ''
                    }`}
                    key={subject.code}
                  >
                    <header className="academic-subject-heading">
                      <div>
                        <h4>
                          {subject.name}
                          {!subject.code.startsWith('P23-') && (
                            <span> ({subject.code})</span>
                          )}
                        </h4>

                        <p>
                          {subject.credits}{' '}
                          {subject.credits === 1
                            ? 'crédito'
                            : 'créditos'}
                        </p>
                      </div>

                      <span
                        className={`academic-tag academic-tag--${tagStyle}`}
                      >
                        {tag}
                      </span>

                      {state === 'APPROVED' && entry?.retaken && (
                        <span className="academic-retake-badge">
                          ⚑ Recursada
                        </span>
                      )}
                    </header>

                    <label className="academic-field">
                      Mi estado

                      <select
                        value={state}
                        disabled={disabled || blocked}
                        onChange={event =>
                          onChange(
                            subject.code,
                            event.target.value as PersonalStatus
                          )
                        }
                      >
                        <option value="NOT_TAKEN">
                          Pendiente
                        </option>

                        <option value="IN_PROGRESS">
                          Cursando
                        </option>

                        <option value="COMPLETED">
                          Final pendiente
                        </option>

                        <option value="RETAKEN">
                          Recursada
                        </option>

                        <option
                          value="APPROVED"
                          disabled={blockers.length > 0 && state !== 'APPROVED'}
                        >
                          Aprobada
                        </option>
                      </select>
                    </label>

                    {blockers.length > 0 && state !== 'APPROVED' && (
                      <p className="academic-notice academic-notice--blocked">
                        Bloqueada: {blockers.join(' · ')}.
                      </p>
                    )}

                    {(state === 'APPROVED' ||
                      state === 'COMPLETED') && (
                      <div className="academic-subject-fields">
                        <label className="academic-field">
                          Nota (opcional)

                          <input
                            type="number"
                            min={state === 'APPROVED' ? 4 : 1}
                            max={10}
                            step={1}
                            value={entry?.grade ?? ''}
                            disabled={disabled}
                            onChange={event =>
                              onChange(subject.code, state, {
                                grade: event.target.value
                                  ? Number(event.target.value)
                                  : null,
                              })
                            }
                          />
                        </label>

                        <label className="academic-field">
                          Fecha (opcional)

                          <input
                            type="date"
                            value={entry?.date ?? ''}
                            max={today}
                            disabled={disabled}
                            onChange={event =>
                              onChange(subject.code, state, {
                                date: event.target.value || null,
                              })
                            }
                          />
                        </label>
                      </div>
                    )}

                    {(subject.prerequisites.length > 0 ||
                      blockers.length > 0) && (
                      <details className="academic-subject-details">
                        <summary>Correlatividades y requisitos</summary>

                        <ul>
                          {subject.prerequisites.map(item => (
                            <li key={item.code}>
                              {item.name}:{' '}
                              {approvedCodes.has(item.code) ? 'Aprobada' : 'Pendiente'}
                            </li>
                          ))}

                          {blockers
                            .filter(reason =>
                              !reason.startsWith('Correlativas pendientes:')
                            )
                            .map(reason => (
                              <li key={reason}>{reason}</li>
                            ))}
                        </ul>
                      </details>
                    )}
                  </article>
                );
              })}
            </div>
          </section>
        );
      })}

      {shown.length === 0 && (
        <p>No hay materias que coincidan con los filtros.</p>
      )}
    </section>
  );
}
