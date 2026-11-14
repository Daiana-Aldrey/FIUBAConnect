import SubjectSelect from '../../components/SubjectSelect';
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { findMatchingSubject } from '../../utils/subjectQueryMatch';
import type { ExchangeRequest, NewExchangeRequest, Subject } from './model';

interface Props {
  subjects: Subject[];
  requests: ExchangeRequest[];
  onPublish: (request: NewExchangeRequest) => Promise<boolean>;
  available: boolean;
  busy: boolean;
}
export default function RequestForm({ subjects, requests, onPublish, available, busy }: Props) {
  const [searchParams] = useSearchParams();
  const searchKey = searchParams.toString();
  const appliedKeyRef = useRef<string | null>(null);
  const [subjectId, setSubjectId] = useState('');
  const [currentId, setCurrentId] = useState('');
  const [desiredId, setDesiredId] = useState('');
  const [error, setError] = useState('');
  useEffect(() => {
    if (subjectId || !subjects.length || appliedKeyRef.current === searchKey) return;
    const match = findMatchingSubject(subjects, searchParams);
    appliedKeyRef.current = searchKey;
    if (match) {
      setSubjectId(match.id);
      setCurrentId('');
      setDesiredId('');
      setError('');
    }
  }, [subjects, subjectId, searchKey, searchParams]);
  const commissions = subjects.find(subject => subject.id === subjectId)?.commissions ?? [];
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!available || busy) return;
    if (!commissions.some(item => item.id === currentId) || !commissions.some(item => item.id === desiredId) || currentId === desiredId) {
      setError('Elegí una materia y dos comisiones diferentes.');
      return;
    }
    if (requests.some(item => item.subjectId === subjectId && item.currentId === currentId && item.desiredId === desiredId && ['pending', 'matched'].includes(item.status))) {
      setError('Ya tenés una solicitud activa para este cambio. Podés verla en Mis solicitudes.');
      return;
    }
    if (!await onPublish({ subjectId, currentId, desiredId })) return;
    setSubjectId(''); setCurrentId(''); setDesiredId(''); setError('');
  }
  return <section className="exchange-panel" aria-labelledby="exchange-new">
    <p className="exchange-eyebrow">Un nuevo destino</p>
    <h2 id="exchange-new">Nueva solicitud</h2>
    <form onSubmit={submit} className="exchange-form" onChange={() => setError('')}>
      <fieldset disabled={!available || busy}>
      <label htmlFor="exchange-subject">
        <span className="field-label">Materia {!subjectId && <span className="required-tag">Obligatorio</span>}</span>
      </label>
      <SubjectSelect id="exchange-subject" value={subjectId} disabled={!available || busy || !subjects.length} required
        placeholder={subjects.length ? 'Seleccioná una materia' : 'Sin materias disponibles'}
        subjects={[...subjects].sort((a,b) => a.name.localeCompare(b.name, 'es')).map(subject => ({ id: subject.id, name: subject.name }))}
        onChange={value => { setSubjectId(value); setCurrentId(''); setDesiredId(''); setError(''); }} />
      {subjectId && <div className="exchange-fields">
        <div>
          <label htmlFor="exchange-current">
            <span className="field-label">Comisión actual {!currentId && <span className="required-tag">Obligatorio</span>}</span>
          </label>
          <select id="exchange-current" required disabled={!subjectId} value={currentId} onChange={event => {
            setCurrentId(event.target.value);
            if (event.target.value === desiredId) setDesiredId('');
          }}>
            <option value="">La que tenés</option>
            {commissions.map(item => <option key={item.id} value={item.id}>{item.id} · {item.schedule}</option>)}
          </select>
        </div>
        <div>
          <label htmlFor="exchange-desired">
            <span className="field-label">Comisión deseada {!desiredId && <span className="required-tag">Obligatorio</span>}</span>
          </label>
          <select id="exchange-desired" required disabled={!currentId} value={desiredId} onChange={event => setDesiredId(event.target.value)}>
            <option value="">La que buscás</option>
            {commissions.filter(item => item.id !== currentId).map(item => <option key={item.id} value={item.id}>{item.id} · {item.schedule}</option>)}
          </select>
        </div>
      </div>}
      <p className="exchange-muted">Tu solicitud queda activa hasta que la canceles o se concrete el intercambio. Podés rechazar un match y volver a publicar.</p>
      {error && <p className="exchange-error" role="alert">{error}</p>}
      <button className="exchange-button exchange-button--primary" type="submit" disabled={!subjects.length}>{busy ? 'Guardando…' : 'Publicar solicitud'}</button>
      </fieldset>
    </form>
  </section>;
}
