import { Link } from 'react-router-dom';
import { HomeIcon } from '../../components/Icons';
import { statusLabels, type ExchangeRequest, type Subject } from './model';

interface Props {
  request?: ExchangeRequest;
  relatedRequests?: ExchangeRequest[];
  subject?: Subject;
  contact?: ExchangeRequest['contact'];
  busy: boolean;
  available: boolean;
  onSelectRequest?: (id: string) => void;
  onRespond: (id: string, decision: 'accept' | 'reject') => void;
  onCancelSingle?: (id: string) => Promise<boolean>;
  onOpenNewRequest?: () => void;
}

export default function MatchPanel({
  request,
  relatedRequests = [],
  subject,
  contact,
  busy,
  available,
  onSelectRequest,
  onRespond,
  onCancelSingle,
  onOpenNewRequest,
}: Props) {
  const matched = request?.status === 'matched';
  const accepted = request?.status === 'accepted' && request.myAcceptance && request.peerAcceptance;

  const scheduleOf = (commissionId: string) =>
    subject?.commissions.find(item => item.id === commissionId)?.schedule || 'Horario según oferta académica';

  if (!request) {
    return (
      <section className="exchange-panel exchange-inspector" aria-labelledby="exchange-detail-title">
        <div className="exchange-inspector__empty">
          <div className="exchange-empty-card__icon">
            <HomeIcon name="swap" size={22} />
          </div>
          <h2 id="exchange-detail-title">Ninguna solicitud seleccionada</h2>
          <p>Elegí una solicitud de la lista o creá una nueva para inspeccionar horarios y coincidencias.</p>
        </div>
      </section>
    );
  }

  const sameRouteGroup = relatedRequests.filter(
    item =>
      item.subjectId === request.subjectId
      && item.currentId === request.currentId
      && ['pending', 'matched'].includes(item.status),
  );
  const showTargetPills = ['pending', 'matched'].includes(request.status) && sameRouteGroup.length > 1;
  const otherMatched = showTargetPills
    ? sameRouteGroup.find(item => item.id !== request.id && item.status === 'matched')
    : undefined;

  return (
    <section
      className={`exchange-panel exchange-inspector${matched || accepted ? ' exchange-match--active' : ''}`}
      aria-labelledby="exchange-detail-title"
    >
      <header className="exchange-inspector__header">
        <div>
          <p className="exchange-eyebrow">
            <HomeIcon name={matched ? 'bell' : 'people'} size={15} />
            <span>{matched ? 'Notificación · match encontrado' : 'Detalle del intercambio'}</span>
          </p>
          <h2 id="exchange-detail-title">{request.subjectName}</h2>
        </div>

        <span className={`exchange-badge exchange-badge--${request.status}`}>
          {request.status === 'pending' && <span className="exchange-badge__dot" aria-hidden="true" />}
          {request.status === 'matched' && <HomeIcon name="sparkle" size={12} />}
          {request.status === 'accepted' && <HomeIcon name="check-circle" size={12} />}
          <span>{statusLabels[request.status]}</span>
        </span>
      </header>

      <div className="exchange-inspector__body">
        <div className="exchange-comparator">
          <div className="exchange-comparator__box exchange-comparator__box--current">
            <span className="exchange-comparator__label">Tu comisión actual</span>
            <strong className="exchange-comparator__code">{request.currentId}</strong>
            <div className="exchange-comparator__schedule">
              <HomeIcon name="clock" size={14} />
              <span>{scheduleOf(request.currentId)}</span>
            </div>
          </div>

          <div className="exchange-comparator__swap" aria-hidden="true">
            <span>
              <HomeIcon name="swap" size={16} />
            </span>
          </div>

          <div className="exchange-comparator__box exchange-comparator__box--desired">
            <div className="exchange-comparator__label-row">
              <span className="exchange-comparator__label exchange-comparator__label--accent">
                {showTargetPills ? 'Comisiones buscadas' : request.status === 'accepted' ? 'Comisión obtenida' : 'Comisión buscada'}
              </span>
              {showTargetPills && (
                <span className="exchange-comparator__options-count">{sameRouteGroup.length} opciones</span>
              )}
            </div>

            {showTargetPills ? (
              <div className="exchange-target-pills" role="group" aria-label="Comisiones destino de esta materia">
                {sameRouteGroup.map(item => {
                  const active = item.id === request.id;
                  return (
                    <button
                      key={item.id}
                      type="button"
                      className={`exchange-target-pill${active ? ' exchange-target-pill--active' : ''}`}
                      onClick={() => onSelectRequest?.(item.id)}
                    >
                      <span>{item.desiredId}</span>
                      {item.status === 'matched' && <span className="exchange-target-pill__star">★ Match</span>}
                    </button>
                  );
                })}
              </div>
            ) : (
              <strong className="exchange-comparator__code">{request.desiredId}</strong>
            )}

            <div className="exchange-comparator__schedule">
              <HomeIcon name="clock" size={14} />
              <span>{scheduleOf(request.desiredId)}</span>
            </div>
          </div>
        </div>

        {matched && (
          <div className="exchange-status-box exchange-status-box--matched">
            <div className="exchange-status-box__head">
              <HomeIcon name="sparkle" size={16} />
              <strong>¡Hay alguien para intercambiar!</strong>
            </div>
            <p>Solo si los dos aceptan se comparten los datos de contacto para coordinar el cambio.</p>
            {request.myAcceptance && (
              <p className="exchange-notice">Aceptaste el match. Falta la respuesta del otro estudiante.</p>
            )}
            {request.peerAcceptance && (
              <p className="exchange-notice">El otro estudiante ya aceptó. Falta tu respuesta.</p>
            )}
            <div className="exchange-actions">
              <button
                type="button"
                className="exchange-button exchange-button--primary"
                disabled={busy || request.myAcceptance}
                onClick={() => onRespond(request.id, 'accept')}
              >
                {request.myAcceptance ? 'Ya aceptaste' : 'Aceptar match'}
              </button>
              <button
                type="button"
                className="exchange-button"
                disabled={busy}
                onClick={() => onRespond(request.id, 'reject')}
              >
                Rechazar
              </button>
            </div>
          </div>
        )}

        {accepted && (
          <div className="exchange-contact">
            <div className="exchange-status-box__head">
              <HomeIcon name="check-circle" size={18} />
              <strong>¡Ambos aceptaron el intercambio!</strong>
            </div>
            {contact ? (
              <div className="exchange-contact__card">
                <span className="exchange-contact__label">Contacto para coordinar</span>
                <strong>{contact.name}</strong>
                <a href={`mailto:${contact.email}`}>{contact.email}</a>
                <Link className="btn btn--primary exchange-contact__profile" to={`/perfil/${contact.userId}`}>
                  Ver perfil
                </Link>
              </div>
            ) : (
              <p>Intercambio confirmado entre las comisiones {request.currentId} y {request.desiredId}.</p>
            )}
            <p>El intercambio no modifica tu inscripción. Coordinen el trámite por los canales de la facultad.</p>
          </div>
        )}

        {request.status === 'pending' && (
          <div className="exchange-status-box exchange-status-box--pending">
            <div className="exchange-status-box__head">
              <HomeIcon name="bell" size={16} />
              <strong>A la espera de coincidencia en {request.desiredId}</strong>
            </div>
            <p>Tu solicitud está pendiente. Cuando haya una coincidencia compatible, aparecerá acá.</p>

            {otherMatched && (
              <div className="exchange-other-match">
                <span>
                  ¡Tenés una coincidencia lista en la comisión <strong>{otherMatched.desiredId}</strong>!
                </span>
                <button
                  type="button"
                  className="exchange-button exchange-button--small exchange-button--primary"
                  onClick={() => onSelectRequest?.(otherMatched.id)}
                >
                  Ver match en {otherMatched.desiredId}
                </button>
              </div>
            )}
          </div>
        )}

        {showTargetPills && onCancelSingle && (
          <div className="exchange-single-cancel">
            <button
              type="button"
              className="exchange-button exchange-button--small exchange-button--danger"
              disabled={busy}
              onClick={() => onCancelSingle(request.id)}
            >
              Quitar opción {request.desiredId}
            </button>
          </div>
        )}

        {['rejected', 'cancelled'].includes(request.status) && (
          <div className="exchange-status-box exchange-status-box--inactive">
            <div>
              <strong>Solicitud {statusLabels[request.status].toLowerCase()}</strong>
              <p>Esta solicitud ya no está activa. Podés crear una nueva cuando quieras.</p>
            </div>
            {available && onOpenNewRequest && (
              <button type="button" className="exchange-button exchange-button--primary" onClick={onOpenNewRequest}>
                <HomeIcon name="plus" size={15} />
                <span>Nueva solicitud</span>
              </button>
            )}
          </div>
        )}
      </div>
    </section>
  );
}
