import { Link } from 'react-router-dom';
import { HomeIcon } from '../../components/Icons';
import { professorSurname } from '../reviews/professorSurname';
import { periodLabel } from '../reviews/types';
import { statusLabels, type Decision, type Inbox, type JoinRequest } from './groupsApi';

type Actions = { busy: boolean; onDecide: (id: number, decision: Decision) => void };

function RequestCard({ request, received, busy, onDecide }: Actions & { request: JoinRequest; received: boolean }) {
  const { course, status } = request;
  const teacher = professorSurname(course.professors);
  const statusKey = status.toLowerCase();

  return (
    <li className={`wg-request wg-state--${statusKey}`}>
      <div className="wg-request-top">
        <strong>{course.subject}</strong>
        <span className={`wg-request-badge wg-state--${statusKey}`}>
          {status === 'PENDING' && <span className="wg-badge-dot" aria-hidden="true" />}
          {status === 'ACCEPTED' && <HomeIcon name="check-circle" size={12} />}
          <span>{statusLabels[status]}</span>
        </span>
      </div>
      <p className="wg-request-course">
        Comisión {course.commission}{teacher && ` · ${teacher}`} · {periodLabel(course)}
      </p>
      <p className="wg-request-proposal">{request.proposal}</p>
      <p className="wg-request-person">
        <HomeIcon name="people" size={15} />
        <span>{received ? request.applicantName : `Publicado por ${request.ownerName}`}</span>
        <Link
          className="wg-button wg-button--primary wg-button--small wg-profile-link"
          to={`/perfil/${received ? request.applicantId : request.ownerId}`}
        >
          Ver perfil
        </Link>
      </p>
      {request.full && <small className="wg-request-full">Grupo completo</small>}
      {received && status === 'PENDING' && (
        <div className="wg-actions">
          <button
            type="button"
            className="wg-button wg-button--primary wg-button--small"
            disabled={busy || request.full}
            onClick={() => onDecide(request.id, 'accept')}
          >
            Aceptar
          </button>
          <button
            type="button"
            className="wg-button wg-button--small"
            disabled={busy}
            onClick={() => onDecide(request.id, 'reject')}
          >
            Rechazar
          </button>
        </div>
      )}
    </li>
  );
}

export default function RequestInbox({ inbox, busy, onDecide }: Actions & { inbox: Inbox }) {
  return (
    <>
      {(['received', 'sent'] as const).map(box => {
        const received = box === 'received';
        return (
          <section className="wg-mailbox" key={box}>
            <h3>
              <HomeIcon name={received ? 'download' : 'arrow'} size={15} />
              <span>{received ? 'Recibidas' : 'Enviadas'}</span>
              <span className="wg-mail-count">{inbox[box].length}</span>
            </h3>
            {inbox[box].length ? (
              <ul>
                {inbox[box].map(request => (
                  <RequestCard
                    key={request.id}
                    request={request}
                    received={received}
                    busy={busy}
                    onDecide={onDecide}
                  />
                ))}
              </ul>
            ) : (
              <p className="wg-mail-empty">
                {received ? 'Todavía no recibiste solicitudes.' : 'Todavía no enviaste solicitudes.'}
              </p>
            )}
          </section>
        );
      })}
    </>
  );
}
