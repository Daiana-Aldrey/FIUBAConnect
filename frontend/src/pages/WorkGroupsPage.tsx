import PageHeading from '../components/PageHeading';
import PublishAction from '../components/PublishAction';
import GroupCourseFields, { ResourceNotice } from '../features/groups/GroupCourseFields';
import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import { useApiResource } from '../hooks/useApiResource';
import PublishGroupForm, { type GroupDraft } from '../features/groups/PublishGroupForm';
import RequestInbox from '../features/groups/RequestInbox';
import { completeGroup, publishGroup, requestToJoin, resolveRequest, statusLabels, type Inbox, type WorkGroup } from '../features/groups/groupsApi';
import '../styles/connections.css';
import '../features/groups/groups.css';

export default function WorkGroupsPage() {
  const [searchParams] = useSearchParams();
  const [subjectId, setSubject] = useState('');
  const [sectionId, setSection] = useState('');
  const [mineOnly, setMineOnly] = useState(() => searchParams.get('mine') === 'true');
  useEffect(() => {
    if (searchParams.get('mine') === 'true') {
      setMineOnly(true);
    }
  }, [searchParams]);
  const [publishing, setPublishing] = useState(false);
  const [busy, setBusy] = useState(false);
  const lock = useRef(false);
  const [notice, setNotice] = useState('');
  const [error, setError] = useState('');
  const groups = useApiResource<WorkGroup[]>(mineOnly ? '/api/work-groups/mine' : sectionId ? `/api/work-groups?${new URLSearchParams({ subjectId, sectionId })}` : null);
  const inbox = useApiResource<Inbox>('/api/work-groups/requests');

  function clearFeedback() { setNotice(''); setError(''); }
  async function run(action: () => Promise<void>, message: string) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    clearFeedback();
    try {
      await action();
      setNotice(message);
    } catch (cause) {
      setError(cause instanceof TypeError ? 'No pudimos conectarnos. Actualizá para comprobar el estado.'
        : cause instanceof Error ? cause.message : 'No pudimos completar la operación.');
    } finally {
      inbox.retry();
      groups.retry();
      lock.current = false;
      setBusy(false);
    }
  }
  function publish(draft: GroupDraft) {
    void run(async () => {
      await publishGroup(draft);
      setSubject(String(draft.subjectId));
      setSection(String(draft.sectionId));
      setPublishing(false);
    }, 'Tu grupo ya está publicado.');
  }
  const filtersLocked = busy || publishing;
  return <section className="connections-page wg-page">
    <Link to="/vida-universitaria" className="connections-back"><HomeIcon name="chevron-left" size={16} />Vida universitaria</Link>
    <header className="wg-heading"><div><PageHeading title="Grupos de trabajo" description="Encontrá un grupo para tu cursada o publicá tu propuesta." /></div>
      <PublishAction disabled={busy} onClick={() => { clearFeedback(); setPublishing(true); }}>Publicar un grupo</PublishAction>
    </header>
    <div className="wg-view-switch" role="group" aria-label="Filtrar publicaciones">
      <button aria-pressed={!mineOnly} disabled={filtersLocked} onClick={() => setMineOnly(false)}>Por comisión</button>
      <button aria-pressed={mineOnly} disabled={filtersLocked} onClick={() => setMineOnly(true)}>Mis publicaciones</button>
    </div>
    {!mineOnly && <GroupCourseFields id="search" subjectId={subjectId} sectionId={sectionId} disabled={filtersLocked}
      onChange={(subject, section) => { setSubject(subject); setSection(section); clearFeedback(); }} />}
    {notice && <p className="wg-notice" role="status">{notice}</p>}
    {!publishing && error && <p className="wg-error" role="alert">{error}</p>}
      {publishing && <PublishGroupForm initialSubject={subjectId} initialSection={sectionId} error={error} busy={busy} onPublish={publish} onCancel={() => { setPublishing(false); clearFeedback(); }} />}
    <h2>{mineOnly ? 'Mis publicaciones' : 'Grupos disponibles'}</h2>
    <div className="wg-layout"><div className="wg-results">
      {!mineOnly && !sectionId && <p>Elegí una materia y una comisión para ver sus grupos.</p>}
      <ResourceNotice resource={groups} />
      {groups.data?.length === 0 && <p className="wg-card">{mineOnly ? 'Todavía no publicaste ningún grupo.' : 'No hay grupos disponibles para esta materia y comisión.'}</p>}
      {groups.data?.map(group => {
        const sent = inbox.data?.sent.find(request => request.groupId === group.id);
        return <article className="wg-card" key={group.id}><h3>{group.proposal}</h3>
          {group.subject && <p>{group.subject} · Comisión {group.commission} · {group.semester}C {group.year}</p>}
          <p><strong>{group.memberCount}/{group.capacity} integrantes</strong>{group.memberCount >= group.capacity && ' · Grupo completo'}</p>
          {group.availability && <p><strong>Disponibilidad:</strong> {group.availability}</p>}
          <div className="wg-card-footer">
            {group.mine ? <>
              <span className="wg-request-badge wg-state--owner">Tu grupo</span>
              {group.memberCount < group.capacity && <button disabled={busy}
                onClick={() => void run(() => completeGroup(group.id), 'Tu grupo quedó completo.')}>
                Marcar como completo
              </button>}
            </> : sent ? <span className={`wg-request-badge wg-state--${sent.status.toLowerCase()}`}>
              Solicitud {statusLabels[sent.status].toLowerCase()}
            </span> : group.memberCount < group.capacity && <button className="wg-primary wg-join" disabled={busy || !inbox.data}
              onClick={() => void run(() => requestToJoin(group.id), 'Tu solicitud quedó pendiente.')}>Solicitar unirme</button>}
          </div>
        </article>;
      })}
    </div><aside className="wg-card wg-inbox"><div className="wg-heading"><h2>Mis solicitudes</h2>
      <button disabled={busy || inbox.loading} onClick={() => { inbox.retry(); groups.retry(); }}>Actualizar</button></div>
      <ResourceNotice resource={inbox} />
      {inbox.data && <RequestInbox inbox={inbox.data} busy={busy} onDecide={(id, decision) =>
        void run(() => resolveRequest(id, decision), decision === 'accept' ? 'Aceptaste la solicitud de ingreso.' : 'Rechazaste la solicitud de ingreso.')} />}
    </aside></div>
  </section>;
}
