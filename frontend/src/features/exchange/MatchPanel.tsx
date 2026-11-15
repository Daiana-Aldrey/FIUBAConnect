import { HomeIcon } from '../../components/Icons';
import { statusLabels, type ExchangeRequest, type Subject } from './model';

interface Props {
  request?: ExchangeRequest;
  subject?: Subject;
  contact?: { name: string; email: string };
  busy: boolean;
  onRespond: (id: string, decision: 'accept' | 'reject') => void;
}
export default function MatchPanel({ request, subject, contact, busy, onRespond }: Props) {
  const matched = request?.status === 'matched';
  const accepted = request?.status === 'accepted' && request.myAcceptance && request.peerAcceptance;
  return <section className={`exchange-panel exchange-match${matched || accepted ? ' exchange-match--active' : ''}`} aria-labelledby="exchange-detail-title">
    <p className="exchange-eyebrow"><HomeIcon name={matched ? 'bell' : 'people'} size={16} />{matched ? 'Notificación · match encontrado' : 'Tu intercambio'}</p>
    <h2 id="exchange-detail-title">{matched ? '¡Hay alguien para intercambiar!' : accepted ? '¡Ambos aceptaron!' : request?.status === 'pending' ? 'A la espera de una coincidencia' : request ? `Solicitud ${statusLabels[request.status].toLowerCase()}` : 'Tus coincidencias, acá'}</h2>
    {request ? <>
      <p className="exchange-muted">{request.subjectName}</p>
      <div className="exchange-directions">
        <div><span>Vos</span><strong>{request.currentId} <HomeIcon name="arrow-right" size={13} /> {request.desiredId}</strong>
          <small>{subject?.commissions.find(item => item.id === request.desiredId)?.schedule}</small></div>
        <div><span>{matched || accepted ? 'Otro estudiante' : 'Cambio inverso buscado'}</span><strong>{request.desiredId} <HomeIcon name="arrow-right" size={13} /> {request.currentId}</strong>
          <small>{subject?.commissions.find(item => item.id === request.currentId)?.schedule}</small></div>
      </div>
      {matched && <>
        <p className="exchange-muted">Solo si los dos aceptan se comparten los datos de contacto para coordinar el cambio.</p>
        {request.myAcceptance && <p className="exchange-notice">Aceptaste el match. Falta la respuesta del otro estudiante.</p>}
        {request.peerAcceptance && <p className="exchange-notice">El otro estudiante ya aceptó. Falta tu respuesta.</p>}
        <div className="exchange-actions">
          <button className="exchange-button exchange-button--primary" disabled={busy || request.myAcceptance} onClick={() => onRespond(request.id, 'accept')}>{request.myAcceptance ? 'Ya aceptaste' : 'Aceptar match'}</button>
          <button className="exchange-button" disabled={busy} onClick={() => onRespond(request.id, 'reject')}>Rechazar</button>
        </div>
      </>}
      {accepted && contact && <div className="exchange-contact">
        <strong>Contacto para coordinar</strong><span>{contact.name}</span><a href={`mailto:${contact.email}`}>{contact.email}</a>
        <p>El intercambio no modifica tu inscripción. Coordinen el trámite por los canales de la facultad.</p>
      </div>}
      {request.status === 'pending' && <p className="exchange-muted">Tu solicitud está pendiente. Cuando haya una coincidencia compatible, aparecerá acá.</p>}
      {['rejected', 'cancelled'].includes(request.status) && <p className="exchange-muted">Esta solicitud ya no está activa. Podés crear una nueva desde el formulario.</p>}

    </> : <p className="exchange-muted">Cuando tengas una solicitud, vas a poder consultar su estado y las coincidencias en este espacio.</p>}
  </section>;
}
