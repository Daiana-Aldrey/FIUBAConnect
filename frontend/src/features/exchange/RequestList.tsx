import { statusLabels, type ExchangeRequest } from './model';

export default function RequestList({ requests, available }: { requests: ExchangeRequest[]; available: boolean }) {
  return <section className="exchange-panel exchange-requests" aria-labelledby="exchange-list">
    <div className="exchange-list-heading"><div><p className="exchange-eyebrow">Seguí tus cambios</p><h2 id="exchange-list">Mis solicitudes</h2></div></div>
    {!requests.length ? <p className="exchange-empty">{available ? 'Todavía no tenés solicitudes. Cuando publiques una, aparecerá acá.' : 'Tus solicitudes aparecerán acá cuando estén disponibles.'}</p> :
      <table className="exchange-table">
        <caption className="exchange-sr-only">Solicitudes de cambio de comisión</caption>
        <thead><tr><th scope="col">Materia</th><th scope="col">Cambio</th><th scope="col">Estado</th></tr></thead>
        <tbody>{requests.map(request => <tr key={request.id}>
          <th scope="row">{request.subjectName}</th>
          <td data-label="Cambio">{request.currentId} → {request.desiredId}</td>
          <td data-label="Estado"><span className={`exchange-badge exchange-badge--${request.status}`}>{statusLabels[request.status]}</span></td>
        </tr>)}</tbody>
      </table>}
  </section>;
}
