import { useState } from 'react';
import { HomeIcon } from '../../components/Icons';
import { statusLabels, type ExchangeRequest } from './model';

export interface RequestCardGroup {
  key: string;
  subjectId: string;
  subjectName: string;
  currentId: string;
  items: ExchangeRequest[];
}

interface Props {
  groups: RequestCardGroup[];
  tab: 'active' | 'history';
  available: boolean;
  selectedId?: string;
  busy: boolean;
  onSelect: (id: string) => void;
  onCancelGroup: (ids: string[]) => Promise<boolean>;
  onCreateNew: () => void;
}

export default function RequestList({
  groups,
  tab,
  available,
  selectedId,
  busy,
  onSelect,
  onCancelGroup,
  onCreateNew,
}: Props) {
  const [cancellingKey, setCancellingKey] = useState<string | null>(null);

  async function cancelGroup(ids: string[]) {
    if (await onCancelGroup(ids)) setCancellingKey(null);
  }

  return (
    <section className="exchange-list-column" aria-labelledby="exchange-list">
      <div className="exchange-list-heading">
        <h2 id="exchange-list">Mis solicitudes</h2>
        <span className="exchange-list-caption">Seleccioná una para ver el detalle</span>
      </div>

      {!groups.length ? (
        <div className="exchange-empty-card">
          <div className="exchange-empty-card__icon">
            <HomeIcon name="swap" size={22} />
          </div>
          <h3>
            {!available
              ? 'Tus solicitudes aparecerán acá'
              : tab === 'active'
                ? 'No tenés solicitudes activas'
                : 'Sin solicitudes en el historial'}
          </h3>
          <p>
            {!available
              ? 'Tus solicitudes aparecerán acá cuando estén disponibles.'
              : tab === 'active'
                ? 'Creá una nueva solicitud para encontrar un compañero de intercambio.'
                : 'Acá aparecerán tus intercambios aceptados, rechazados o cancelados.'}
          </p>
          {available && tab === 'active' && (
            <button type="button" className="exchange-button exchange-button--primary" onClick={onCreateNew}>
              <HomeIcon name="plus" size={15} />
              <span>Nueva solicitud</span>
            </button>
          )}
        </div>
      ) : (
        <div className="exchange-cards">
          {groups.map(group => {
            const isSelected = group.items.some(item => item.id === selectedId);
            const matchedItems = group.items.filter(item => item.status === 'matched');
            const primaryStatus = matchedItems.length > 0 ? 'matched' : group.items[0].status;
            const canCancel = tab === 'active' && group.items.some(item => ['pending', 'matched'].includes(item.status));
            const targetCodes = group.items.map(item => item.desiredId).join(', ');
            const waitingPeer = matchedItems.some(item => item.myAcceptance && !item.peerAcceptance);
            const peerWaitingMe = matchedItems.some(item => !item.myAcceptance && item.peerAcceptance);

            const selectDefault = () => {
              if (isSelected) return;
              const preferred = matchedItems[0] ?? group.items[0];
              if (preferred) onSelect(preferred.id);
            };

            const badgeLabel = tab === 'active'
              ? matchedItems.length > 0
                ? matchedItems.length === 1
                  ? '¡1 coincidencia disponible!'
                  : `¡${matchedItems.length} coincidencias disponibles!`
                : statusLabels.pending
              : statusLabels[primaryStatus];

            return (
              <article
                key={group.key}
                className={`exchange-card${isSelected ? ' exchange-card--selected' : ''}`}
                tabIndex={0}
                aria-current={isSelected ? 'true' : undefined}
                onClick={selectDefault}
                onKeyDown={event => {
                  if (event.target === event.currentTarget && (event.key === 'Enter' || event.key === ' ')) {
                    event.preventDefault();
                    selectDefault();
                  }
                }}
              >
                {isSelected && (
                  <span className="exchange-card__indicator" aria-hidden="true">
                    <HomeIcon name="chevron" size={14} />
                  </span>
                )}

                <div className="exchange-card__top">
                  <div className="exchange-card__title-group">
                    <h3>{group.subjectName}</h3>
                    {waitingPeer && (
                      <small className="exchange-waiting">Esperando al otro estudiante</small>
                    )}
                    {!waitingPeer && peerWaitingMe && (
                      <small className="exchange-waiting exchange-waiting--highlight">El otro estudiante ya aceptó</small>
                    )}
                  </div>
                  <span className={`exchange-badge exchange-badge--${primaryStatus}`}>
                    {primaryStatus === 'pending' && <span className="exchange-badge__dot" aria-hidden="true" />}
                    {primaryStatus === 'matched' && <HomeIcon name="sparkle" size={12} />}
                    {primaryStatus === 'accepted' && <HomeIcon name="check-circle" size={12} />}
                    <span>{badgeLabel}</span>
                  </span>
                </div>

                <div className="exchange-card__route-box">
                  <div>
                    <span className="exchange-card__route-label">Tu comisión</span>
                    <strong>{group.currentId}</strong>
                  </div>
                  <span className="exchange-card__route-arrow" aria-hidden="true">
                    <HomeIcon name="arrow-right" size={15} />
                  </span>
                  <div className="exchange-card__route-target">
                    <span className="exchange-card__route-label">
                      {primaryStatus === 'accepted' ? 'Comisión obtenida' : 'Buscás'}
                    </span>
                    <strong>{targetCodes}</strong>
                  </div>
                </div>

                {canCancel && (
                  <div className="exchange-card__footer" onClick={event => event.stopPropagation()}>
                    <button
                      type="button"
                      className="exchange-button exchange-button--small exchange-button--danger"
                      disabled={busy}
                      onClick={() => setCancellingKey(curr => (curr === group.key ? null : group.key))}
                      aria-label={`Cancelar solicitud de ${group.subjectName}`}
                    >
                      Cancelar
                    </button>
                  </div>
                )}

                {canCancel && cancellingKey === group.key && (
                  <div
                    className="exchange-confirm"
                    role="group"
                    aria-label={`Confirmar cancelación de ${group.subjectName}`}
                    onClick={event => event.stopPropagation()}
                  >
                    <p>
                      {group.items.length > 1
                        ? `¿Cancelar las ${group.items.length} búsquedas activas de esta materia?`
                        : '¿Cancelar esta solicitud?'}
                    </p>
                    <div className="exchange-row-actions">
                      <button
                        type="button"
                        className="exchange-button exchange-button--small exchange-button--danger"
                        disabled={busy}
                        onClick={() => cancelGroup(group.items.map(item => item.id))}
                      >
                        {busy ? 'Guardando…' : 'Sí, cancelar'}
                      </button>
                      <button
                        type="button"
                        className="exchange-button exchange-button--small"
                        disabled={busy}
                        onClick={() => setCancellingKey(null)}
                      >
                        Volver
                      </button>
                    </div>
                  </div>
                )}
              </article>
            );
          })}
        </div>
      )}

      <p className="exchange-footnote">
        Los datos de contacto se muestran únicamente cuando ambas personas aceptan el match.
      </p>
    </section>
  );
}
