import { Fragment, useEffect, useRef, useState } from 'react';
import type { AcademicSubject } from '../../api/academic';
import { MIN_SEARCH_HINT, isQueryTooShort } from '../../utils/search';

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
  // Materias con cambios sin guardar (se marcan con borde ámbar)
  changedCodes: Set<string>;
  // Materias ya aprobadas y guardadas: no se pueden modificar
  lockedCodes: Set<string>;
  // Al cambiar, lleva a la materia: quita filtros, abre su solapa y hace scroll
  focusRequest: { code: string } | null;
  invalidCode: string | null;
  errorMessage?: string;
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

// Cantidad de materias visibles por solapa antes de "Ver más"
const PREVIEW_COUNT = 5;

// Cuatrimestres del plan (segundo ciclo) para subdividir las obligatorias
const PLAN_SEMESTER_LABELS: Record<number, string> = {
  3: 'Tercer cuatrimestre',
  4: 'Cuarto cuatrimestre',
  5: 'Quinto cuatrimestre',
  6: 'Sexto cuatrimestre',
  7: 'Séptimo cuatrimestre',
  8: 'Octavo cuatrimestre',
  9: 'Noveno cuatrimestre',
  10: 'Décimo cuatrimestre',
};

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

function toggled(set: Set<string>, key: string) {
  const next = new Set(set);
  if (next.has(key)) {
    next.delete(key);
  } else {
    next.add(key);
  }
  return next;
}

export default function AcademicSubjectCatalog({
  subjects,
  draft,
  changedCodes,
  lockedCodes,
  focusRequest,
  invalidCode,
  errorMessage,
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

  // Arranca abierta la primera solapa que todavía no está completa
  const [openCategories, setOpenCategories] = useState<Set<string>>(() => {
    const first = categories.find(group =>
      subjects.some(subject =>
        subject.category === group &&
        draft[subject.code]?.state !== 'APPROVED'
      )
    );
    return new Set(first ? [first] : []);
  });
  const [expandedCategories, setExpandedCategories] = useState<Set<string>>(new Set());
  const [expandedSubjects, setExpandedSubjects] = useState<Set<string>>(new Set());

  // Scroll pendiente hasta que la materia esté renderizada (después de abrir su solapa)
  const pendingScroll = useRef<string | null>(null);

  useEffect(() => {
    if (!focusRequest) return;
    const subject = subjects.find(item => item.code === focusRequest.code);
    if (!subject) return;

    setSearch('');
    setCategory('all');
    setFilter('all');
    setOpenCategories(previous => new Set(previous).add(subject.category));
    setExpandedCategories(previous => new Set(previous).add(subject.category));
    setExpandedSubjects(previous => new Set(previous).add(subject.code));
    pendingScroll.current = subject.code;
  }, [focusRequest]);

  useEffect(() => {
    const code = pendingScroll.current;
    if (!code) return;

    const element = document.getElementById(`academic-subject-${code}`);
    if (!element) return;

    pendingScroll.current = null;
    element.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });

  // Si una materia tiene datos inválidos, se despliega para que se vea el error
  useEffect(() => {
    const subject = subjects.find(item => item.code === invalidCode);
    if (!subject) return;

    setOpenCategories(previous => new Set(previous).add(subject.category));
    setExpandedCategories(previous => new Set(previous).add(subject.category));
    setExpandedSubjects(previous => new Set(previous).add(subject.code));
  }, [invalidCode, subjects]);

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

  const trimmedSearch = search.trim();
  const searchTooShort = isQueryTooShort(trimmedSearch);

  const shown = subjects.filter(subject => {
    const state = draft[subject.code]?.state ?? 'NOT_TAKEN';

    const display =
      state !== 'NOT_TAKEN'
        ? state
        : requirements(subject).length === 0
          ? 'ELIGIBLE'
          : 'BLOCKED';

    const matchesSearch = trimmedSearch === ''
      ? true
      : !searchTooShort && plain(subject.name).includes(plain(trimmedSearch));

    return (
      matchesSearch &&
      (category === 'all' || subject.category === category) &&
      (filter === 'all' || display === filter)
    );
  });

  // Con algún filtro activo se muestran todas las coincidencias desplegadas
  const filtering =
    trimmedSearch !== '' || category !== 'all' || filter !== 'all';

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
        {searchTooShort
          ? `${MIN_SEARCH_HINT} Mostrando 0 de ${subjects.length} materias.`
          : `Mostrando ${shown.length} de ${subjects.length} materias.`}
      </p>

      {categories.map(group => {
        // Dentro de la solapa: primero por cuatrimestre del plan y después por nombre
        const items = shown
          .filter(subject => subject.category === group)
          .sort((a, b) =>
            (a.planSemester ?? 99) - (b.planSemester ?? 99) ||
            a.name.localeCompare(b.name, 'es-AR')
          );

        if (!items.length) return null;

        const groupSubjects = subjects.filter(subject => subject.category === group);
        const countState = (state: PersonalStatus) =>
          groupSubjects.filter(subject => draft[subject.code]?.state === state).length;
        const approved = countState('APPROVED');
        const inProgress = countState('IN_PROGRESS');
        const percent = (count: number) => `${(count / groupSubjects.length) * 100}%`;

        const open = filtering || openCategories.has(group);
        const showAll = filtering || expandedCategories.has(group);
        const visible = showAll ? items : items.slice(0, PREVIEW_COUNT);
        const hidden = items.length - PREVIEW_COUNT;

        return (
          <section key={group} className="academic-category">
            <h3 className="academic-category-heading">
              <button
                type="button"
                className="academic-category-header"
                aria-expanded={open}
                onClick={() => setOpenCategories(previous => toggled(previous, group))}
              >
                <span className="academic-caret" aria-hidden="true">▶</span>
                <span className="academic-category-name">{group}</span>

                <span className="academic-category-bar" aria-hidden="true">
                  <span
                    className="academic-category-bar--approved"
                    style={{ width: percent(approved) }}
                  />
                  <span
                    className="academic-category-bar--in-progress"
                    style={{ width: percent(inProgress) }}
                  />
                </span>

                <span className="academic-category-summary">
                  {approved} de {groupSubjects.length} aprobadas
                  {inProgress > 0 && ` · ${inProgress} cursando`}
                </span>
              </button>
            </h3>

            {open && (
              <div className="academic-subject-list">
                {visible.map((subject, index) => {
                  const semester = subject.planSemester;
                  const startsSemester =
                    semester != null &&
                    semester !== visible[index - 1]?.planSemester;

                  return (
                    <Fragment key={subject.code}>
                      {startsSemester && (
                        <h4 className="academic-semester-heading">
                          {PLAN_SEMESTER_LABELS[semester] ?? `Cuatrimestre ${semester}`}
                        </h4>
                      )}

                      <SubjectRow
                        subject={subject}
                        entry={draft[subject.code]}
                        blockers={requirements(subject)}
                        approvedCodes={approvedCodes}
                        expanded={expandedSubjects.has(subject.code)}
                        changed={changedCodes.has(subject.code)}
                        locked={lockedCodes.has(subject.code)}
                        invalid={invalidCode === subject.code}
                        errorMessage={invalidCode === subject.code ? errorMessage : undefined}
                        disabled={disabled}
                        today={today}
                        onToggle={() =>
                          setExpandedSubjects(previous => toggled(previous, subject.code))
                        }
                        onExpand={() =>
                          setExpandedSubjects(previous => new Set(previous).add(subject.code))
                        }
                        onChange={onChange}
                      />
                    </Fragment>
                  );
                })}

                {!filtering && hidden > 0 && (
                  <button
                    type="button"
                    className="academic-show-more"
                    onClick={() =>
                      setExpandedCategories(previous => toggled(previous, group))
                    }
                  >
                    {showAll
                      ? 'Ver menos ▴'
                      : `Ver ${hidden} ${hidden === 1 ? 'materia' : 'materias'} más ▾`}
                  </button>
                )}
              </div>
            )}
          </section>
        );
      })}

      {shown.length === 0 && (
        <p>No hay materias que coincidan con los filtros.</p>
      )}
    </section>
  );
}

interface SubjectRowProps {
  subject: AcademicSubject;
  entry: SubjectDraft | undefined;
  blockers: string[];
  approvedCodes: Set<string>;
  expanded: boolean;
  changed: boolean;
  locked: boolean;
  invalid: boolean;
  errorMessage?: string;
  disabled: boolean;
  today: string;
  onToggle: () => void;
  onExpand: () => void;
  onChange: Props['onChange'];
}

function SubjectRow({
  subject,
  entry,
  blockers,
  approvedCodes,
  expanded,
  changed,
  locked,
  invalid,
  errorMessage,
  disabled,
  today,
  onToggle,
  onExpand,
  onChange,
}: SubjectRowProps) {
  const state = entry?.state ?? 'NOT_TAKEN';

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

  const showBlockers = blockers.length > 0 && state !== 'APPROVED';
  // Nota y fecha siempre visibles, pero solo se cargan al aprobar o terminar la cursada
  const gradeEnabled = state === 'APPROVED' || state === 'COMPLETED';
  const showRequirements = subject.prerequisites.length > 0 || blockers.length > 0;
  const detailsId = `academic-subject-details-${subject.code}`;

  return (
    <article
      id={`academic-subject-${subject.code}`}
      className={`academic-subject${
        invalid ? ' academic-subject--invalid' : ''
      }${expanded ? ' academic-subject--expanded' : ''}${
        changed ? ' academic-subject--changed' : ''
      }`}
    >
      <div className="academic-subject-row">
        <button
          type="button"
          className="academic-subject-toggle"
          aria-expanded={expanded}
          aria-controls={detailsId}
          onClick={onToggle}
        >
          <span className="academic-caret" aria-hidden="true">▶</span>
          <span className="academic-subject-name">
            {subject.name}
            {!subject.code.startsWith('P23-') && (
              <span> ({subject.code})</span>
            )}
          </span>
        </button>

        <span className="academic-subject-credits">
          {subject.credits} créd.
        </span>

        <span className="academic-subject-tags">
          <span className={`academic-tag academic-tag--${tagStyle}`}>
            {tag}
          </span>

          {state === 'APPROVED' && entry?.retaken && (
            <span className="academic-retake-badge">
              ⚑ Recursada
            </span>
          )}
        </span>

        <select
          aria-label={`Mi estado en ${subject.name}`}
          value={state}
          disabled={disabled || locked || blocked}
          onChange={event => {
            const next = event.target.value as PersonalStatus;
            // Al aprobar o terminar la cursada se muestran los campos de nota y fecha
            if (next === 'APPROVED' || next === 'COMPLETED') onExpand();
            onChange(subject.code, next);
          }}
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

        {locked && (
          <span className="academic-subject-locked">Aprobada: no se puede modificar</span>
        )}
      </div>

      {expanded && (
        <div id={detailsId} className="academic-subject-details">
          <div className="academic-subject-main">
            {showBlockers && (
              <p className="academic-notice academic-notice--blocked">
                Bloqueada: {blockers.join(' · ')}.
              </p>
            )}

            <div className="academic-subject-fields">
              <label className="academic-field">
                <span className="field-label">
                  Nota {!entry?.grade && <span className="opcional-tag">Opcional</span>}
                </span>

                <input
                  type="number"
                  min={state === 'APPROVED' ? 4 : 1}
                  max={10}
                  step={1}
                  value={entry?.grade ?? ''}
                  disabled={disabled || locked || !gradeEnabled}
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
                <span className="field-label">
                  Fecha {!entry?.date && <span className="opcional-tag">Opcional</span>}
                </span>

                <input
                  type="date"
                  value={entry?.date ?? ''}
                  max={today}
                  disabled={disabled || locked || !gradeEnabled}
                  onChange={event =>
                    onChange(subject.code, state, {
                      date: event.target.value || null,
                    })
                  }
                />
              </label>
            </div>

            <div className="form-error-slot" aria-live="polite">
              {invalid && (
                <p className="inline-error-message" role="alert">
                  {errorMessage || (state === 'APPROVED' ? 'La materia aprobada debe tener una nota entre 4 y 10.' : 'Datos inválidos en esta materia.')}
                </p>
              )}
            </div>
          </div>

          {showRequirements && (
            <div className="academic-requirements">
              <h4>Correlatividades y requisitos</h4>

              <ul>
                {subject.prerequisites.map(item => {
                  const done = approvedCodes.has(item.code);
                  return (
                    <li key={item.code}>
                      <span>{item.name}</span>
                      <span
                        className={`academic-tag academic-tag--${
                          done ? 'approved' : 'blocked'
                        }`}
                      >
                        {done ? 'Aprobada' : 'Pendiente'}
                      </span>
                    </li>
                  );
                })}

                {blockers
                  .filter(reason =>
                    !reason.startsWith('Correlativas pendientes:')
                  )
                  .map(reason => (
                    <li key={reason}>
                      <span>{reason}</span>
                    </li>
                  ))}
              </ul>
            </div>
          )}
        </div>
      )}
    </article>
  );
}
