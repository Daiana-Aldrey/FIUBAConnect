import PageHeading from '../components/PageHeading';
import GroupCourseFields, { ResourceNotice } from '../features/groups/GroupCourseFields';
import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import UserAvatar from '../components/UserAvatar';
import { useApiResource } from '../hooks/useApiResource';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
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
  const [notice, setNotice] = useAutoDismiss('', 3000);
  const [actionError, setActionError] = useAutoDismiss('', 4000);
  const [publishError, setPublishError] = useState('');

  const groups = useApiResource<WorkGroup[]>(
    mineOnly
      ? '/api/work-groups/mine'
      : sectionId
        ? `/api/work-groups?${new URLSearchParams({ subjectId, sectionId })}`
        : null,
  );
  const inbox = useApiResource<Inbox>('/api/work-groups/requests');

  function clearFeedback() {
    setNotice('');
    setActionError('');
    setPublishError('');
  }

  async function run(action: () => Promise<void>, message: string, onError: (msg: string) => void = setActionError) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    clearFeedback();
    try {
      await action();
      setNotice(message);
    } catch (cause) {
      onError(
        cause instanceof TypeError
          ? 'No pudimos conectarnos. Actualizá para comprobar el estado.'
          : cause instanceof Error
            ? cause.message
            : 'No pudimos completar la operación.',
      );
    } finally {
      inbox.retry();
      groups.retry();
      lock.current = false;
      setBusy(false);
    }
  }

  function publish(draft: GroupDraft) {
    void run(
      async () => {
        await publishGroup(draft);
        setSubject(String(draft.subjectId));
        setSection(String(draft.sectionId));
        setPublishing(false);
      },
      'Tu grupo ya está publicado.',
      setPublishError,
    );
  }

  const filtersLocked = busy || publishing;
  const pendingReceivedCount = inbox.data?.received.filter(r => r.status === 'PENDING').length ?? 0;

  return (
    <section className="connections-page wg-page">
      {notice && (
        <div className="toast-notification toast-notification--success" role="status">
          {notice}
        </div>
      )}
      {actionError && (
        <div className="toast-notification toast-notification--error" role="alert">
          {actionError}
        </div>
      )}

      <Link to="/vida-universitaria" className="connections-back">
        <HomeIcon name="chevron-left" size={16} />Vida universitaria
      </Link>

      <header className="wg-header-row">
        <div>
          <PageHeading
            eyebrow="Equipos de cursada"
            title="Grupos de trabajo"
            description="Encontrá un grupo para tu cursada o publicá tu propuesta."
          />
        </div>
        <button
          type="button"
          className="wg-button wg-button--primary wg-header-cta"
          disabled={busy}
          onClick={() => {
            clearFeedback();
            setPublishing(true);
          }}
        >
          <HomeIcon name="plus" size={16} />
          <span>Publicar un grupo</span>
        </button>
      </header>

      <div className="wg-tabs-bar">
        <div className="wg-tabs" role="tablist" aria-label="Filtrar publicaciones">
          <button
            type="button"
            role="tab"
            aria-selected={!mineOnly}
            className={`wg-tab${!mineOnly ? ' wg-tab--active' : ''}`}
            disabled={filtersLocked}
            onClick={() => setMineOnly(false)}
          >
            <span>Por comisión</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={mineOnly}
            className={`wg-tab${mineOnly ? ' wg-tab--active' : ''}`}
            disabled={filtersLocked}
            onClick={() => setMineOnly(true)}
          >
            <span>Mis publicaciones</span>
            {mineOnly && groups.data && (
              <span className="wg-tab__count">{groups.data.length}</span>
            )}
          </button>
        </div>

        <p className="wg-tabs-note">
          <HomeIcon name="people" size={14} />
          <span>Coordiná integrantes por materia y comisión</span>
        </p>
      </div>

      {!mineOnly && (
        <div className="wg-filter-card">
          <GroupCourseFields
            id="search"
            subjectId={subjectId}
            sectionId={sectionId}
            disabled={filtersLocked}
            onChange={(subject, section) => {
              setSubject(subject);
              setSection(section);
              clearFeedback();
            }}
          />
        </div>
      )}

      {publishing && (
        <PublishGroupForm
          initialSubject={subjectId}
          initialSection={sectionId}
          error={publishError}
          onClearError={() => setPublishError('')}
          busy={busy}
          onPublish={publish}
          onCancel={() => {
            setPublishing(false);
            clearFeedback();
          }}
        />
      )}

      <div className="wg-layout">
        <div className="wg-main-column">
          <div className="wg-list-heading">
            <h2>{mineOnly ? 'Mis publicaciones' : 'Grupos disponibles'}</h2>
            {groups.data && (
              <span className="wg-list-caption">
                {groups.data.length} {groups.data.length === 1 ? 'grupo' : 'grupos'}
              </span>
            )}
          </div>

          <div className="wg-results">
            {!mineOnly && !sectionId && (
              <div className="wg-empty-card">
                <div className="wg-empty-card__icon">
                  <HomeIcon name="search" size={22} />
                </div>
                <h3>Elegí una materia y una comisión</h3>
                <p>Seleccioná la materia y la cátedra arriba para ver los grupos disponibles o publicá el tuyo.</p>
              </div>
            )}

            <ResourceNotice resource={groups} />

            {groups.data?.length === 0 && (
              <div className="wg-empty-card">
                <div className="wg-empty-card__icon">
                  <HomeIcon name="people" size={22} />
                </div>
                <h3>{mineOnly ? 'Todavía no publicaste ningún grupo' : 'No hay grupos disponibles'}</h3>
                <p>
                  {mineOnly
                    ? 'Cuando publiques una propuesta de grupo, aparecerá en este espacio.'
                    : 'No hay grupos publicados para esta materia y comisión todavía.'}
                </p>
                <button
                  type="button"
                  className="wg-button wg-button--primary"
                  disabled={busy}
                  onClick={() => {
                    clearFeedback();
                    setPublishing(true);
                  }}
                >
                  <HomeIcon name="plus" size={15} />
                  <span>Publicar un grupo</span>
                </button>
              </div>
            )}

            {groups.data?.map(group => {
              const sent = inbox.data?.sent.find(request => request.groupId === group.id);
              const isFull = group.memberCount >= group.capacity;
              const vacancies = Math.max(0, group.capacity - group.memberCount);

              return (
                <article className="wg-card" key={group.id}>
                  <div className="wg-card__top">
                    <h3>{group.proposal}</h3>
                    {group.mine ? (
                      <span className="wg-request-badge wg-state--owner">Tu grupo</span>
                    ) : sent ? (
                      <span className={`wg-request-badge wg-state--${sent.status.toLowerCase()}`}>
                        {sent.status === 'PENDING' && <span className="wg-badge-dot" aria-hidden="true" />}
                        {sent.status === 'ACCEPTED' && <HomeIcon name="check-circle" size={12} />}
                        <span>Solicitud {statusLabels[sent.status].toLowerCase()}</span>
                      </span>
                    ) : isFull ? (
                      <span className="wg-request-badge wg-state--full">Completo</span>
                    ) : (
                      <span className="wg-request-badge wg-state--open">
                        {vacancies} {vacancies === 1 ? 'vacante' : 'vacantes'}
                      </span>
                    )}
                  </div>

                  {group.subject && (
                    <p className="wg-card__course">
                      {group.subject} · Comisión {group.commission} · {group.semester}C {group.year}
                    </p>
                  )}

                  <div className="wg-card__meta">
                    <span className="wg-meta-pill">
                      <HomeIcon name="people" size={13} />
                      <strong>{group.memberCount}/{group.capacity} integrantes</strong>
                      {isFull && <span>· Grupo completo</span>}
                    </span>
                    {group.availability && (
                      <span className="wg-meta-pill">
                        <HomeIcon name="clock" size={13} />
                        <span>{group.availability}</span>
                      </span>
                    )}
                  </div>

                  {group.members.length > 0 && (
                    <div className="wg-members">
                      <span className="wg-members__title">Integrantes</span>
                      <ul>
                        {group.members.map(member => (
                          <li key={member.userId}>
                            <UserAvatar
                              as="span"
                              className="wg-members__avatar"
                              name={member.name}
                              avatarUrl={member.avatarUrl}
                              fallbackMode="single"
                            />
                            <span className="wg-members__name">{member.name}</span>
                            <Link
                              className="wg-button wg-button--primary wg-button--small wg-profile-link"
                              to={`/perfil/${member.userId}`}
                            >
                              Ver perfil
                            </Link>
                          </li>
                        ))}
                      </ul>
                      {group.memberCount > group.members.length && (
                        <small>y {group.memberCount - group.members.length} más</small>
                      )}
                    </div>
                  )}

                  {(group.mine && !isFull) || (!group.mine && !sent && !isFull) ? (
                    <div className="wg-card-footer">
                      {group.mine && !isFull && (
                        <button
                          type="button"
                          className="wg-button wg-button--small"
                          disabled={busy}
                          onClick={() => void run(() => completeGroup(group.id), 'Tu grupo quedó completo.')}
                        >
                          Marcar como completo
                        </button>
                      )}
                      {!group.mine && !sent && !isFull && (
                        <button
                          type="button"
                          className="wg-button wg-button--primary wg-join"
                          disabled={busy || !inbox.data}
                          onClick={() => void run(() => requestToJoin(group.id), 'Tu solicitud quedó pendiente.')}
                        >
                          Solicitar unirme
                        </button>
                      )}
                    </div>
                  ) : null}
                </article>
              );
            })}
          </div>
        </div>

        <aside className="wg-inbox-panel">
          <header className="wg-inbox-panel__header">
            <div>
              <span className="wg-eyebrow">Bandeja</span>
              <div className="wg-inbox-panel__title-row">
                <h2>Mis solicitudes</h2>
                {pendingReceivedCount > 0 && (
                  <span className="wg-mail-count">{pendingReceivedCount}</span>
                )}
              </div>
            </div>
            <button
              type="button"
              className="wg-button wg-button--small"
              disabled={busy || inbox.loading}
              onClick={() => {
                inbox.retry();
                groups.retry();
              }}
            >
              Actualizar
            </button>
          </header>

          <div className="wg-inbox-panel__body">
            <ResourceNotice resource={inbox} />
            {inbox.data && (
              <RequestInbox
                inbox={inbox.data}
                busy={busy}
                onDecide={(id, decision) =>
                  void run(
                    () => resolveRequest(id, decision),
                    decision === 'accept'
                      ? 'Aceptaste la solicitud de ingreso.'
                      : 'Rechazaste la solicitud de ingreso.',
                  )
                }
              />
            )}
          </div>
        </aside>
      </div>
    </section>
  );
}
