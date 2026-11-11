import { useState, type FormEvent } from 'react';
import { useModalDialog } from '../../hooks/useModalDialog';
import GroupCourseFields from './GroupCourseFields';
import type { Publication } from './groupsApi';
import '../reviews/review-form.css';

export type GroupDraft = Publication;
export default function PublishGroupForm({ initialSubject, initialSection, busy, error, onPublish, onCancel }: {
  initialSubject: string; initialSection: string; busy: boolean; error: string;
  onPublish: (draft: GroupDraft) => void; onCancel: () => void;
}) {
  const dialog = useModalDialog();
  const [subject, setSubject] = useState(initialSubject);
  const [section, setSection] = useState(initialSection);
  const [proposal, setProposal] = useState('');
  const [availability, setAvailability] = useState('');
  const [current, setCurrent] = useState('1');
  const [total, setTotal] = useState('');
  const members = Number(current), capacity = Number(total);
  const validSize = Number.isInteger(members) && members >= 1 && Number.isInteger(capacity) && capacity > members;
  const proposalTooLong = proposal.length > 300;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!busy && section && proposal.trim() && !proposalTooLong && validSize) onPublish({ subjectId: Number(subject), sectionId: Number(section),
      proposal, availability, memberCount: members, capacity });
  }
  return <dialog ref={dialog} className="review-dialog wg-dialog" aria-labelledby="wg-publish-title"
    onCancel={e => { e.preventDefault(); if (!busy) onCancel(); }}>
    <header className="review-dialog-heading"><div><h2 id="wg-publish-title">Publicar un grupo</h2></div>
      <button type="button" disabled={busy} onClick={onCancel} aria-label="Cerrar formulario">×</button></header>
    <form className="review-compose" onSubmit={submit}>
      <fieldset className="review-form-body" disabled={busy}>
        <GroupCourseFields id="publish" subjectId={subject} sectionId={section} disabled={busy} required
          onChange={(id, next) => { setSubject(id); setSection(next); }} />
        <label>
          <span className="field-label">¿Para qué trabajo buscan integrantes? {!proposal.trim() && <span className="required-tag">Obligatorio</span>}</span>
          <textarea required maxLength={300} aria-invalid={proposalTooLong || undefined}
            aria-describedby={proposalTooLong ? 'group-proposal-error' : undefined}
            value={proposal} onChange={e => setProposal(e.target.value)}
            placeholder="Por ejemplo, buscamos un integrante para el TP2." />
          <small>{proposal.length}/300 caracteres<strong role="status">{proposal.length === 300 ? ' · Llegaste al límite.' : ''}</strong></small>
          {proposalTooLong && (
            <span id="group-proposal-error" className="review-form-error" role="alert">
              La descripción no puede superar los 300 caracteres.
            </span>
          )}
        </label>
        <div className="review-compose-grid">
          <label>
            <span className="field-label">Integrantes actuales, incluyéndote {!current && <span className="required-tag">Obligatorio</span>}</span>
            <input type="number" required min={1} step={1} value={current} onChange={e => setCurrent(e.target.value)} />
          </label>
          <label>
            <span className="field-label">Total de integrantes {!total && <span className="required-tag">Obligatorio</span>}</span>
            <input type="number" required min={Math.max(2, members + 1)} step={1} value={total} onChange={e => setTotal(e.target.value)} />
          </label>
        </div>
        <p aria-live="polite">{validSize ? `${members}/${capacity} integrantes · ${capacity - members} ${(capacity - members) === 1 ? 'vacante' : 'vacantes'}` : 'Para publicar, el grupo debe tener al menos una vacante.'}</p>
        <label>
          <span className="field-label">Disponibilidad {!availability.trim() && <span className="opcional-tag">Opcional</span>}</span>
          <input value={availability} onChange={e => setAvailability(e.target.value)} />
        </label>
      </fieldset>
      {error && <p className="review-form-error" role="alert">{error}</p>}
      <footer className="review-compose-footer"><div className="review-compose-actions">
        <button type="button" disabled={busy} onClick={onCancel}>Cancelar</button>
        <button className="wg-primary" disabled={busy || !section || !proposal.trim() || proposalTooLong || !validSize}>{busy ? 'Publicando…' : 'Publicar grupo'}</button>
      </div></footer>
    </form>
  </dialog>;
}
