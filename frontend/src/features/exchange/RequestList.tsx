import { useState } from 'react';
import { HomeIcon } from '../../components/Icons';
import { statusLabels, type ExchangeRequest } from './model';

interface Props {
  requests: ExchangeRequest[];
  available: boolean;
  selectedId?: string;
  busy: boolean;
  onSelect: (id: string) => void;
  onCancel: (id: string) => Promise<boolean>;
}
export default function RequestList({ requests, available, selectedId, busy, onSelect, onCancel }: Props) {
  const [cancellingId, setCancellingId] = useState<string | null>(null);
  async function cancel(id: string) {
    if (await onCancel(id)) setCancellingId(null);
  }
  return <section className="exchange-panel exchange-requests" aria-labelledby="exchange-list">
    <div className="exchange-list-heading"><div><p className="exchange-eyebrow">Seguí tus cambios</p><h2 id="exchange-list">Mis solicitudes</h2></div>
      {available && <span className="exchange-count">{requests.filter(request => ['pending', 'matched'].includes(request.status)).length} activas</span>}
    </div>
    {!requests.length ? <p className="exchange-empty">{available ? 'Todavía no tenés solicitudes. Cuando publiques una, aparecerá acá.' : 'Tus solicitudes aparecerán acá cuando estén disponibles.'}</p> :
      <table className="exchange-table">
        <caption className="exchange-sr-only">Solicitudes de cambio de comisión</caption>
        <thead><tr><th scope="col">Materia</th><th scope="col">Cambio</th><th scope="col">Estado</th><th scope="col">Acciones</th></tr></thead>
        <tbody>{requests.map(request => {
          const canCancel = ['pending', 'matched'].includes(request.status);
          const detailLabel = request.status === 'matched' ? 'Ver match' : request.status === 'accepted' ? 'Ver contacto' : 'Ver detalle';
          return <tr key={request.id} className={request.id === selectedId ? 'exchange-row--selected' : ''}>
            <th scope="row">{request.subjectName}</th>
            <td data-label="Cambio"><span className="exchange-route">{request.currentId} <HomeIcon name="arrow-right" size={12} /> {request.desiredId}</span></td>
            <td data-label="Estado"><span className={`exchange-badge exchange-badge--${request.status}`}>{statusLabels[request.status]}</span>
              {request.status === 'matched' && request.myAcceptance && <small className="exchange-waiting">Esperando al otro estudiante</small>}
            </td>
            <td><div className="exchange-row-actions">
              <button className="exchange-button exchange-button--small" aria-label={`${detailLabel} de ${request.subjectName}, ${request.currentId} a ${request.desiredId}`} onClick={() => onSelect(request.id)}>{detailLabel}</button>
              {canCancel && <button className="exchange-button exchange-button--small exchange-button--danger" disabled={busy} onClick={() => setCancellingId(request.id)} aria-label={`Cancelar solicitud de ${request.subjectName}`}>Cancelar</button>}
            </div>
              {canCancel && cancellingId === request.id && <div className="exchange-confirm" role="group" aria-label={`Confirmar cancelación de ${request.subjectName}`}>
                <p>¿Cancelar esta solicitud?</p><div className="exchange-row-actions">
                  <button className="exchange-button exchange-button--small exchange-button--danger" disabled={busy} onClick={() => cancel(request.id)}>{busy ? 'Guardando…' : 'Sí, cancelar'}</button>
                  <button className="exchange-button exchange-button--small" disabled={busy} onClick={() => setCancellingId(null)}>Volver</button>
                </div>
              </div>}
            </td>
          </tr>;
        })}</tbody>
      </table>}
    <p className="exchange-footnote">Los datos de contacto se muestran únicamente cuando ambas personas aceptan el match.</p>
  </section>;
}
