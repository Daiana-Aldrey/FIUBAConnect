import { useRef, useState, type FormEvent } from 'react';
import { HomeIcon } from '../../components/Icons';
import { useModalDialog } from '../../hooks/useModalDialog';
import GroupCourseFields from './GroupCourseFields';
import type { Publication } from './groupsApi';

export type GroupDraft = Publication;

export default function PublishGroupForm({
  initialSubject,
  initialSection,
  busy,
  error,
  onClearError,
  onPublish,
  onCancel,
}: {
  initialSubject: string;
  initialSection: string;
  busy: boolean;
  error: string;
  onClearError?: () => void;
  onPublish: (draft: GroupDraft) => void;
  onCancel: () => void;
}) {
  const closeRef = useRef<HTMLButtonElement>(null);
  const dialog = useModalDialog(closeRef);
  const [subject, setSubject] = useState(initialSubject);
  const [section, setSection] = useState(initialSection);
  const [proposal, setProposal] = useState('');
  const [availability, setAvailability] = useState('');
  const [current, setCurrent] = useState('1');
  const [total, setTotal] = useState('');
  const members = Number(current);
  const capacity = Number(total);
  const validSize = Number.isInteger(members) && members >= 1 && Number.isInteger(capacity) && capacity > members;
  const proposalTooLong = proposal.length > 300;
  const vacancies = validSize ? capacity - members : 0;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!busy && section && proposal.trim() && !proposalTooLong && validSize) {
      onPublish({
        subjectId: Number(subject),
        sectionId: Number(section),
        proposal,
        availability,
        memberCount: members,
        capacity,
      });
    }
  }

  return (
    <dialog
      ref={dialog}
      className="wg-modal"
      aria-labelledby="wg-publish-title"
      onCancel={e => {
        e.preventDefault();
        if (!busy) onCancel();
      }}
      onClick={e => {
        if (e.target === dialog.current && !busy) onCancel();
      }}
    >
      <div className="wg-modal__shell">
        <header className="wg-modal__header">
          <div>
            <span className="wg-eyebrow">Equipos de cursada</span>
            <h2 id="wg-publish-title" className="wg-modal__title">Publicar un grupo</h2>
          </div>
          <button
            ref={closeRef}
            type="button"
            className="wg-modal__close"
            disabled={busy}
            onClick={onCancel}
            aria-label="Cerrar formulario"
          >
            <HomeIcon name="x" size={18} />
          </button>
        </header>

        <form className="wg-modal__form" onSubmit={submit} onChange={() => onClearError?.()}>
          <div className="wg-modal__body">
            <fieldset className="wg-modal__fieldset" disabled={busy}>
              <GroupCourseFields
                id="publish"
                subjectId={subject}
                sectionId={section}
                disabled={busy}
                required
                onChange={(id, next) => {
                  setSubject(id);
                  setSection(next);
                  onClearError?.();
                }}
              />

              <div className="wg-field">
                <label htmlFor="wg-proposal-input">
                  <span className="field-label">
                    ¿Para qué trabajo buscan integrantes? {!proposal.trim() && <span className="required-tag">Obligatorio</span>}
                  </span>
                </label>
                <textarea
                  id="wg-proposal-input"
                  required
                  maxLength={300}
                  rows={2}
                  aria-invalid={proposalTooLong || undefined}
                  aria-describedby={proposalTooLong ? 'group-proposal-error' : undefined}
                  value={proposal}
                  onChange={e => setProposal(e.target.value)}
                  placeholder="Por ejemplo, buscamos un integrante para el TP2."
                />
                <div className="wg-field-meta">
                  <small>
                    {proposal.length}/300 caracteres
                    <strong role="status">{proposal.length === 300 ? ' · Llegaste al límite.' : ''}</strong>
                  </small>
                </div>
                {proposalTooLong && (
                  <span id="group-proposal-error" className="wg-form-error" role="alert">
                    La descripción no puede superar los 300 caracteres.
                  </span>
                )}
              </div>

              <div className="wg-modal__grid-2">
                <div className="wg-field">
                  <label htmlFor="wg-members-input">
                    <span className="field-label">
                      Integrantes actuales, incluyéndote {!current && <span className="required-tag">Obligatorio</span>}
                    </span>
                  </label>
                  <input
                    id="wg-members-input"
                    type="number"
                    required
                    min={1}
                    step={1}
                    value={current}
                    onChange={e => setCurrent(e.target.value)}
                  />
                </div>
                <div className="wg-field">
                  <label htmlFor="wg-capacity-input">
                    <span className="field-label">
                      Total de integrantes {!total && <span className="required-tag">Obligatorio</span>}
                    </span>
                  </label>
                  <input
                    id="wg-capacity-input"
                    type="number"
                    required
                    min={Math.max(2, members + 1)}
                    step={1}
                    value={total}
                    onChange={e => setTotal(e.target.value)}
                  />
                </div>
              </div>

              <p className="wg-vacancies-hint" aria-live="polite">
                {validSize
                  ? `${members}/${capacity} integrantes · ${vacancies} ${vacancies === 1 ? 'vacante' : 'vacantes'}`
                  : 'Para publicar, el grupo debe tener al menos una vacante.'}
              </p>

              <div className="wg-field">
                <label htmlFor="wg-availability-input">
                  <span className="field-label">
                    Disponibilidad {!availability.trim() && <span className="opcional-tag">Opcional</span>}
                  </span>
                </label>
                <input
                  id="wg-availability-input"
                  value={availability}
                  onChange={e => setAvailability(e.target.value)}
                  placeholder="Ej. Martes y jueves después de las 19h"
                />
              </div>

              <div className="wg-error-slot" aria-live="polite">
                {error && <p className="wg-form-error" role="alert">{error}</p>}
              </div>
            </fieldset>
          </div>

          <footer className="wg-modal__footer">
            <button type="button" className="wg-button" disabled={busy} onClick={onCancel}>
              Cancelar
            </button>
            <button
              type="submit"
              className="wg-button wg-button--primary"
              disabled={busy || !section || !proposal.trim() || proposalTooLong || !validSize}
            >
              {busy ? 'Publicando…' : 'Publicar grupo'}
            </button>
          </footer>
        </form>
      </div>
    </dialog>
  );
}
