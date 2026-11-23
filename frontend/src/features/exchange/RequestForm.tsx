import SubjectSelect from '../../components/SubjectSelect';
import { HomeIcon } from '../../components/Icons';
import { useModalDialog } from '../../hooks/useModalDialog';
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import type { ExchangeRequest, NewExchangeRequest, Subject } from './model';

interface Props {
  subjects: Subject[];
  requests: ExchangeRequest[];
  initialSubjectId?: string;
  onPublish: (request: NewExchangeRequest) => Promise<boolean>;
  onClose: () => void;
  available: boolean;
  busy: boolean;
  serverError?: string;
  onClearServerError?: () => void;
}

export default function RequestForm({
  subjects,
  requests,
  initialSubjectId = '',
  onPublish,
  onClose,
  available,
  busy,
  serverError = '',
  onClearServerError,
}: Props) {
  const closeButtonRef = useRef<HTMLButtonElement>(null);
  const dialog = useModalDialog(closeButtonRef);

  const activeCurrentFor = (id: string) =>
    requests.find(item => item.subjectId === id && ['pending', 'matched'].includes(item.status))?.currentId ?? '';

  const [subjectId, setSubjectId] = useState(initialSubjectId);
  const [currentId, setCurrentId] = useState(() => activeCurrentFor(initialSubjectId));
  const [desiredId, setDesiredId] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!initialSubjectId) return;
    setSubjectId(initialSubjectId);
    setCurrentId(activeCurrentFor(initialSubjectId));
    setDesiredId('');
    setError('');
  }, [initialSubjectId]);

  const commissions = subjects.find(subject => subject.id === subjectId)?.commissions ?? [];
  const activeForSubject = requests.filter(
    item => item.subjectId === subjectId && ['pending', 'matched'].includes(item.status),
  );
  const acceptedForSubject = Boolean(subjectId) && requests.some(
    item => item.subjectId === subjectId && item.status === 'accepted',
  );
  const lockedCurrentId = activeForSubject[0]?.currentId ?? '';
  const effectiveCurrentId = lockedCurrentId || currentId;
  const activeDesiredIds = new Set(activeForSubject.map(item => item.desiredId));
  const displayError = error || serverError;
  const slotMessage = displayError || (acceptedForSubject
    ? 'Ya tenés un intercambio confirmado para esta materia en este período.'
    : '');

  function clearErrors() {
    setError('');
    onClearServerError?.();
  }

  function handleClose() {
    if (busy) return;
    clearErrors();
    onClose();
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!available || busy) return;
    clearErrors();
    if (acceptedForSubject) {
      setError('Ya tenés un intercambio confirmado para esta materia.');
      return;
    }
    if (
      !commissions.some(item => item.id === effectiveCurrentId)
      || !commissions.some(item => item.id === desiredId)
      || effectiveCurrentId === desiredId
    ) {
      setError('Elegí una materia y dos comisiones diferentes.');
      return;
    }
    if (lockedCurrentId && effectiveCurrentId !== lockedCurrentId) {
      setError(`Ya tenés una solicitud activa desde la comisión ${lockedCurrentId}. Debés mantener la misma comisión actual.`);
      return;
    }
    if (activeDesiredIds.has(desiredId)) {
      setError(`Ya tenés una solicitud activa para cambiar de ${effectiveCurrentId} a ${desiredId}. Podés verla en Mis solicitudes.`);
      return;
    }
    if (!await onPublish({ subjectId, currentId: effectiveCurrentId, desiredId })) return;
    setSubjectId('');
    setCurrentId('');
    setDesiredId('');
    clearErrors();
    onClose();
  }

  return (
    <dialog
      ref={dialog}
      className="exchange-modal"
      aria-labelledby="exchange-new"
      onCancel={event => {
        event.preventDefault();
        handleClose();
      }}
      onClick={event => {
        if (event.target === dialog.current) handleClose();
      }}
    >
      <div className="exchange-modal__shell">
        <header className="exchange-modal__header">
          <div>
            <span className="exchange-eyebrow">Intercambio 1x1</span>
            <h2 id="exchange-new" className="exchange-modal__title">Nueva solicitud de cambio</h2>
          </div>
          <button
            ref={closeButtonRef}
            type="button"
            className="exchange-modal__close"
            disabled={busy}
            onClick={handleClose}
            aria-label="Cerrar modal"
          >
            <HomeIcon name="x" size={18} />
          </button>
        </header>

        <form onSubmit={submit} className="exchange-form exchange-modal__form" onChange={clearErrors}>
          <fieldset className="exchange-modal__body" disabled={!available || busy}>
            <div className="exchange-modal__field">
              <label htmlFor="exchange-subject">
                <span className="field-label">1. Materia en curso {!subjectId && <span className="required-tag">Obligatorio</span>}</span>
              </label>
              <SubjectSelect
                id="exchange-subject"
                value={subjectId}
                disabled={!available || busy || !subjects.length}
                required
                placeholder={subjects.length ? 'Seleccioná una materia en curso' : 'Sin materias en curso'}
                subjects={[...subjects]
                  .sort((a, b) => a.name.localeCompare(b.name, 'es'))
                  .map(subject => ({ id: subject.id, name: subject.name }))}
                onChange={value => {
                  setSubjectId(value);
                  setCurrentId(activeCurrentFor(value));
                  setDesiredId('');
                  clearErrors();
                }}
              />
              {available && !subjects.length && (
                <p className="exchange-hint">
                  Solo aparecen las materias marcadas como &quot;Cursando&quot; en{' '}
                  <Link to="/situacion-academica">Situación académica</Link>.
                </p>
              )}
            </div>

            {subjectId && (
              <div className="exchange-fields">
                <div>
                  <label htmlFor="exchange-current">
                    <span className="field-label">2. Comisión actual {!effectiveCurrentId && <span className="required-tag">Obligatorio</span>}</span>
                  </label>
                  <select
                    id="exchange-current"
                    required
                    disabled={!subjectId || Boolean(lockedCurrentId) || acceptedForSubject}
                    value={effectiveCurrentId}
                    onChange={event => {
                      setCurrentId(event.target.value);
                      if (event.target.value === desiredId) setDesiredId('');
                    }}
                  >
                    <option value="">La que tenés</option>
                    {commissions.map(item => (
                      <option key={item.id} value={item.id}>
                        {item.id} · {item.schedule}
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label htmlFor="exchange-desired">
                    <span className="field-label">3. Comisión deseada {!desiredId && <span className="required-tag">Obligatorio</span>}</span>
                  </label>
                  <select
                    id="exchange-desired"
                    required
                    disabled={!effectiveCurrentId || acceptedForSubject}
                    value={desiredId}
                    onChange={event => setDesiredId(event.target.value)}
                  >
                    <option value="">La que buscás</option>
                    {commissions
                      .filter(item => item.id !== effectiveCurrentId)
                      .map(item => (
                        <option key={item.id} value={item.id} disabled={activeDesiredIds.has(item.id)}>
                          {item.id} · {item.schedule}{activeDesiredIds.has(item.id) ? ' (Ya solicitada)' : ''}
                        </option>
                      ))}
                  </select>
                </div>
              </div>
            )}

            {lockedCurrentId && !acceptedForSubject && (
              <p className="exchange-hint">
                Ya tenés una solicitud activa desde la comisión <strong>{lockedCurrentId}</strong>. Podés sumar otra comisión deseada manteniendo la misma comisión actual.
              </p>
            )}

            <div className="exchange-error-slot" aria-live="polite">
              {slotMessage && (
                <p className="exchange-error" role={displayError ? 'alert' : 'status'}>
                  {slotMessage}
                </p>
              )}
            </div>

            <p className="exchange-muted">
              Tu solicitud queda activa hasta que la canceles o se concrete el intercambio. Para concretarlo, ambos estudiantes deben aceptar el match.
            </p>
          </fieldset>

          <footer className="exchange-modal__footer">
            <button type="button" className="exchange-button" disabled={busy} onClick={handleClose}>
              Cancelar
            </button>
            <button
              className="exchange-button exchange-button--primary"
              type="submit"
              disabled={!available || busy || !subjects.length || acceptedForSubject}
            >
              {busy ? 'Guardando…' : 'Publicar solicitud'}
            </button>
          </footer>
        </form>
      </div>
    </dialog>
  );
}
