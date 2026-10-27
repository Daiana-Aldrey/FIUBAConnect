import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import AcademicSubjectCatalog, {
  type SubjectDraft,
  type PersonalStatus,
} from '../components/academic/AcademicSubjectCatalog';
import {
  fetchAcademicPlans,
  fetchAcademicProgress,
  fetchAcademicStatus,
  saveAcademicProgress,
  selectAcademicPlan,
  type AcademicPlanOption,
  type AcademicProgress,
  type AcademicStatus,
} from '../api/academic';
import '../styles/academic.css';

type Draft = Record<string, SubjectDraft>;

function fromProgress(progress: AcademicProgress): Draft {
  const result: Draft = {};

  for (const item of progress.approvedSubjects) {
    result[item.subjectCode] = {
      state: 'APPROVED',
      grade: item.grade,
      date: item.approvedOn,
      retaken: false,
    };
  }

  for (const item of progress.courses) {
    result[item.subjectCode] = {
      state: item.state,
      grade: item.grade,
      date: item.completedOn,
      retaken: false,
    };
  }

  for (const code of progress.retakenSubjects ?? []) {
    result[code] = {
      ...(result[code] ?? {
        state: 'RETAKEN',
        grade: null,
        date: null,
      }),
      retaken: true,
    };
  }

  return result;
}

function signature(draft: Draft) {
  return JSON.stringify(
    Object.entries(draft).sort(([a], [b]) => a.localeCompare(b))
  );
}

function today() {
  const date = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');

  return [
    date.getFullYear(),
    pad(date.getMonth() + 1),
    pad(date.getDate()),
  ].join('-');
}

export default function SituacionAcademicaPage() {
  const [plans, setPlans] = useState<AcademicPlanOption[]>([]);
  const [status, setStatus] = useState<AcademicStatus | null>(null);
  const [plan, setPlan] = useState('');

  const [draft, setDraft] = useState<Draft>({});
  const [saved, setSaved] = useState<Draft>({});

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [invalidCode, setInvalidCode] = useState<string | null>(null);

  useEffect(() => {
    let active = true;

    Promise.all([
      fetchAcademicPlans(),
      fetchAcademicStatus(),
      fetchAcademicProgress(),
    ])
      .then(([options, current, progress]) => {
        if (!active) return;

        setPlans(options);
        setStatus(current);
        setPlan(current.planCode ?? '');

        const loaded = fromProgress(progress);
        setDraft(loaded);
        setSaved(loaded);
      })
      .catch((err: unknown) => {
        if (!active) return;

        setError(
          err instanceof Error
            ? err.message
            : 'Error al cargar la información.'
        );
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, []);

  const planChanged = plan !== (status?.planCode ?? '');
  const editChanged = signature(draft) !== signature(saved);
  const dirty = planChanged || editChanged;

  const grades = Object.values(draft)
    .filter(item =>
      item.state === 'APPROVED' &&
      item.grade !== null &&
      Number.isInteger(item.grade)
    )
    .map(item => item.grade as number);

  const average = grades.length
    ? grades.reduce((total, grade) => total + grade, 0)
        / grades.length
    : null;

  function edit(
    code: string,
    state: PersonalStatus,
    changes?: Partial<SubjectDraft>
  ) {
    setMessage('');
    setError('');
    setInvalidCode(null);

    setDraft(previous => {
      const next = { ...previous };

      if (state === 'NOT_TAKEN') {
        delete next[code];
      } else if (previous[code]?.state === state) {
        next[code] = { ...previous[code], ...changes, state };
      } else {
        next[code] = {
          state,
          grade: null,
          date: null,
          retaken: state === 'RETAKEN' || (previous[code]?.retaken ?? false),
        };
      }

      return next;
    });
  }

  async function save() {
    if (!status || !plan || saving || !dirty) return;

    const entries = Object.entries(draft).map(([code, item]) => ({
      code,
      item,
      grade: item.grade == null ? null : Number(item.grade),
      date: item.date?.trim() || null,
    }));

    for (const { code, item, grade, date } of entries) {
      if (item.state !== 'APPROVED' && item.state !== 'COMPLETED') {
        continue;
      }

      const name = status.subjects.find(
        subject => subject.code === code
      )?.name ?? code;

      const min = item.state === 'APPROVED' ? 4 : 1;
      let problem = '';

      if (
        grade !== null &&
        (!Number.isInteger(grade) || grade < min || grade > 10)
      ) {
        problem = `tiene una nota inválida (debe ser un entero entre ${min} y 10)`;
      } else if (date) {
        const parsed = new Date(`${date}T00:00:00Z`);

        const validDate =
          /^\d{4}-\d{2}-\d{2}$/.test(date) &&
          !Number.isNaN(parsed.getTime()) &&
          parsed.toISOString().slice(0, 10) === date &&
          date <= today();

        if (!validDate) {
          problem = 'tiene una fecha inválida o posterior a hoy';
        }
      }

      if (problem) {
        setInvalidCode(code);
        setMessage('');
        setError(`No se guardaron los cambios: ${name} ${problem}.`);

        document.getElementById(`academic-subject-${code}`)
          ?.scrollIntoView({
            behavior: 'smooth',
            block: 'center',
          });

        return;
      }
    }

    setSaving(true);
    setInvalidCode(null);
    setError('');
    setMessage('');

    try {
      if (planChanged) {
        await selectAcademicPlan(plan);
      }

      if (editChanged) {
        await saveAcademicProgress({
          planCode: plan,

          approvedSubjects: entries
            .filter(({ item }) => item.state === 'APPROVED')
            .map(({ code, grade, date }) => ({
              subjectCode: code,
              grade,
              approvedOn: date,
            })),

          courses: entries
            .filter(({ item }) =>
              item.state === 'IN_PROGRESS' ||
              item.state === 'COMPLETED'
            )
            .map(({ code, item, grade, date }) => ({
              subjectCode: code,
              state: item.state as 'IN_PROGRESS' | 'COMPLETED',
              grade: item.state === 'COMPLETED' ? grade : null,
              completedOn: item.state === 'COMPLETED' ? date : null,
            })),

          retakenSubjects: entries
            .filter(({ item }) => item.retaken || item.state === 'RETAKEN')
            .map(({ code }) => code),
        });
      }

      const [freshStatus, freshProgress] = await Promise.all([
        fetchAcademicStatus(),
        fetchAcademicProgress(),
      ]);

      const loaded = fromProgress(freshProgress);

      setStatus(freshStatus);
      setDraft(loaded);
      setSaved(loaded);
      setMessage('Cambios guardados correctamente.');
    } catch (err) {
      setError(
        err instanceof Error
          ? `No se pudieron guardar los cambios: ${err.message}`
          : 'No se pudieron guardar los cambios. Revisá la conexión.'
      );
    } finally {
      setSaving(false);
    }
  }

  if (loading) {
    return (
      <main className="personal-page">
        Cargando situación académica...
      </main>
    );
  }

  return (
    <main className="personal-page academic-page">
      <p className="home-eyebrow">MI CARRERA</p>

      <h1 className="personal-title">
        Situación académica
      </h1>

      <p className="personal-description">
        Consultá tu avance y editá las materias en esta misma página.
      </p>

      {(error || message) && (
        <div
          className={`academic-toast ${
            error ? 'academic-toast--error' : 'academic-toast--success'
          }`}
          role={error ? 'alert' : 'status'}
        >
          <span>{error || message}</span>

          <button
            type="button"
            aria-label="Cerrar notificación"
            onClick={() => {
              setError('');
              setMessage('');
            }}
          >
            ×
          </button>
        </div>
      )}

      {status && (
        <>
          <section className="home-panel personal-form academic-panel">
            <h2>Plan de estudios</h2>

            {!status.careerCode ? (
              <p>
                Primero elegí una carrera en{' '}
                <Link to="/perfil/datos-personales">
                  Datos personales
                </Link>.
              </p>
            ) : (
              <label className="academic-field">
                Mi plan

                <select
                  value={plan}
                  disabled={saving}
                  onChange={event => {
                    setPlan(event.target.value);
                    setDraft({});
                    setSaved({});
                    setMessage('');
                  }}
                >
                  <option value="">Seleccioná un plan</option>

                  {plans.map(option => (
                    <option key={option.code} value={option.code}>
                      {option.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </section>

          {plan &&
            plan === status.planCode &&
            status.catalogAvailable && (
              <>
                <section className="home-panel personal-form academic-panel">
                  <h2>Mi progreso</h2>

                  <div className="academic-stats">
                    <div>
                      <span>Materias aprobadas</span>
                      <strong>{status.approvedCount}</strong>
                    </div>

                    <div>
                      <span>Créditos aprobados</span>
                      <strong>{status.approvedCredits}</strong>
                    </div>

                    <div>
                      <span>Habilitadas para cursar</span>
                      <strong>{status.availableCount}</strong>
                    </div>
                  </div>

                  {average !== null && (
                    <p className="academic-average">
                      Promedio de notas cargadas:{' '}
                      <strong>
                        {average.toLocaleString('es-AR', {
                          minimumFractionDigits: 2,
                          maximumFractionDigits: 2,
                        })}
                      </strong>
                      {' · '}
                      {grades.length}{' '}
                      {grades.length === 1 ? 'materia' : 'materias'}
                    </p>
                  )}

                  {status.creditProgress && (
                    <>
                      <h3>Avance por créditos</h3>

                      <p>
                        <strong>
                          {status.creditProgress.percentage.toLocaleString('es-AR')} %
                        </strong>
                        {' · '}
                        {status.creditProgress.countedCredits} de{' '}
                        {status.creditProgress.requiredCredits} créditos
                      </p>

                      <progress
                        className="academic-progress"
                        value={status.creditProgress.countedCredits}
                        max={status.creditProgress.requiredCredits}
                      />

                      <p>
                        {status.creditProgress.remainingCredits} créditos pendientes
                      </p>

                      <div className="academic-credit-list">
                        {status.creditProgress.categories.map(category => (
                          <div key={category.category}>
                            <strong>{category.category}</strong>

                            <span>
                              {category.countedCredits} /{' '}
                              {category.requiredCredits}
                            </span>
                          </div>
                        ))}
                      </div>
                    </>
                  )}
                </section>

                <AcademicSubjectCatalog
                  subjects={status.subjects}
                  draft={draft}
                  invalidCode={invalidCode}
                  disabled={saving}
                  onChange={edit}
                  today={today()}
                />
              </>
            )}

          {planChanged && plan && (
            <p className="academic-notice">
              Guardá el plan para ver sus materias.
            </p>
          )}

          {!planChanged && plan && !status.catalogAvailable && (
            <p className="academic-notice">
              Las materias de este plan no están disponibles.
            </p>
          )}

          {status.careerCode && (
            <div className="academic-save-bar">
              <span role="status">
                {dirty
                  ? 'Tenés cambios sin guardar.'
                  : 'No hay cambios pendientes.'}
              </span>

              <button
                type="button"
                disabled={!dirty || !plan || saving}
                onClick={() => void save()}
              >
                {saving ? 'Guardando...' : 'Guardar cambios'}
              </button>
            </div>
          )}
        </>
      )}
    </main>
  );
}
