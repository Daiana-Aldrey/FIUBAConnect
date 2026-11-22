import PageHeading from '../components/PageHeading';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAutoDismiss, SUCCESS_TOAST_DURATION } from '../hooks/useAutoDismiss';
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
  const [message, setMessage] = useAutoDismiss('', SUCCESS_TOAST_DURATION);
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
  // La barra de guardado es solo para cambios en las materias: el plan se guarda al elegirlo
  const dirty = editChanged;

  // Materias cuyo estado, nota o fecha difiere de lo guardado (con plan distinto no aplica)
  const changedCodes = new Set(
    planChanged
      ? []
      : [...new Set([...Object.keys(draft), ...Object.keys(saved)])].filter(
          code =>
            JSON.stringify(draft[code] ?? null) !==
            JSON.stringify(saved[code] ?? null)
        )
  );
  // Materias aprobadas en lo guardado: no se pueden cambiar
  const lockedCodes = new Set(
    Object.keys(saved).filter(code => saved[code]?.state === 'APPROVED')
  );
  // Easter egg: todas las obligatorias aprobadas. El género no se guarda todavía,
  // así que el título es neutro ("Ingenierx").
  const obligatorias = status?.subjects.filter(
    subject => subject.category === 'Materias Obligatorias'
  ) ?? [];
  const todasLasObligatorias =
    obligatorias.length > 0 &&
    obligatorias.every(subject => saved[subject.code]?.state === 'APPROVED');

  const firstChanged = status?.subjects.find(subject =>
    changedCodes.has(subject.code)
  );

  const [focusRequest, setFocusRequest] = useState<{ code: string } | null>(null);

  // Avisa al cerrar o recargar la pestaña si quedaron cambios sin guardar
  useEffect(() => {
    if (!dirty) return;

    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault();
    };

    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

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
    // Una materia aprobada guardada no se puede modificar
    if (saved[code]?.state === 'APPROVED') return;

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

  // Guarda el plan elegido y recarga la situación académica de ese plan
  async function savePlanNow(nextPlan: string) {
    if (!nextPlan) return;

    setSaving(true);
    setError('');
    setMessage('');
    setInvalidCode(null);

    try {
      await selectAcademicPlan(nextPlan);

      const [freshStatus, freshProgress] = await Promise.all([
        fetchAcademicStatus(),
        fetchAcademicProgress(),
      ]);

      const loaded = fromProgress(freshProgress);

      setStatus(freshStatus);
      setPlan(freshStatus.planCode ?? nextPlan);
      setDraft(loaded);
      setSaved(loaded);
      setMessage('Plan guardado.');
    } catch (err) {
      setPlan(status?.planCode ?? '');
      setError(
        err instanceof Error
          ? `No se pudo guardar el plan: ${err.message}`
          : 'No se pudo guardar el plan. Revisá la conexión.'
      );
    } finally {
      setSaving(false);
    }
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
      setInvalidCode(null);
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
      <PageHeading eyebrow="MI CARRERA" title="Situación académica" description="Consultá tu avance y editá las materias en esta misma página." />

      {error && !invalidCode && (
        <p className="inline-error-message" role="alert" style={{ marginBottom: 16 }}>
          {error}
        </p>
      )}

      {message && !error && (
        <div
          className="toast-notification toast-notification--success"
          role="status"
        >
          <span>{message}</span>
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
                    const next = event.target.value;
                    setPlan(next);
                    setDraft({});
                    setSaved({});
                    setMessage('');
                    // Elegir el plan se guarda al instante, sin pasar por la barra
                    void savePlanNow(next);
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

                {todasLasObligatorias && (
                  <p className="academic-congrats" role="status">
                    🎓 ¡Felicitaciones, Ingenierx! Aprobaste todas las materias obligatorias del plan.
                  </p>
                )}

                <AcademicSubjectCatalog
                  subjects={status.subjects}
                  draft={draft}
                  changedCodes={changedCodes}
                  lockedCodes={lockedCodes}
                  focusRequest={focusRequest}
                  invalidCode={invalidCode}
                  errorMessage={error}
                  disabled={saving}
                  onChange={edit}
                  today={today()}
                />
              </>
            )}

          {!planChanged && plan && !status.catalogAvailable && (
            <p className="academic-notice">
              Las materias de este plan no están disponibles.
            </p>
          )}

          {plan && dirty && (
            <div className="academic-save-bar" role="region" aria-label="Guardar cambios">
              <span className="academic-save-status" role="status">
                {changedCodes.size > 0 ? (
                  <button
                    type="button"
                    className="academic-save-count"
                    onClick={() =>
                      firstChanged && setFocusRequest({ code: firstChanged.code })
                    }
                  >
                    {changedCodes.size}{' '}
                    {changedCodes.size === 1 ? 'materia con cambios' : 'materias con cambios'}
                  </button>
                ) : dirty ? (
                  'Tenés cambios sin guardar'
                ) : (
                  'Todos los cambios están guardados'
                )}
              </span>

              <button
                type="button"
                className="btn btn--primary"
                disabled={!dirty || saving}
                onClick={() => void save()}
              >
                {saving
                  ? 'Guardando…'
                  : dirty
                    ? 'Guardar cambios'
                    : 'Sin cambios para guardar'}
              </button>
            </div>
          )}
        </>
      )}
    </main>
  );
}
