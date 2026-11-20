import { useEffect, useState } from 'react';
import { HomeIcon } from './Icons';
import type { CampusFloorPlan, CampusMapPlace } from '../data/campusMapTypes';
import { getPlaceMetadata } from '../data/campusPlaceDetails';

type CampusPlaceDetailCardProps = {
  place: CampusMapPlace;
  floor: CampusFloorPlan;
  hasOfficialSheet?: boolean;
  onOpenOfficialSheet?: () => void;
  onClose: () => void;
};

export default function CampusPlaceDetailCard({
  place,
  floor,
  hasOfficialSheet = false,
  onOpenOfficialSheet,
  onClose,
}: CampusPlaceDetailCardProps) {
  const [copied, setCopied] = useState(false);
  const metadata = getPlaceMetadata(place, floor);

  useEffect(() => {
    setCopied(false);
  }, [place.id]);

  async function handleCopyLocation() {
    try {
      await navigator.clipboard?.writeText(metadata.copyText);
      setCopied(true);
    } catch {
      // Fallback en navegadores sin Clipboard API habilitada en contexto local.
      const area = document.createElement('textarea');
      area.value = metadata.copyText;
      area.setAttribute('readonly', '');
      area.style.position = 'fixed';
      area.style.opacity = '0';
      document.body.appendChild(area);
      area.select();
      try {
        document.execCommand('copy');
        setCopied(true);
      } finally {
        document.body.removeChild(area);
      }
    }
  }

  useEffect(() => {
    if (!copied) return;
    const timer = window.setTimeout(() => setCopied(false), 2200);
    return () => window.clearTimeout(timer);
  }, [copied]);

  return (
    <aside
      className="campus-place-card"
      aria-label={`Detalle de ${place.name}`}
    >
      <div className="campus-place-card-top">
        <div className="campus-place-card-badges">
          <span className="campus-place-category-badge">
            <span
              className="campus-place-category-dot"
              style={{ backgroundColor: metadata.categoryColor }}
              aria-hidden="true"
            />
            {metadata.categoryLabel}
          </span>
          {metadata.code && (
            <span className="campus-place-code-badge">{metadata.code}</span>
          )}
        </div>
        <button
          type="button"
          className="campus-place-close-btn"
          aria-label="Cerrar ficha de ambiente"
          onClick={onClose}
        >
          <HomeIcon name="close" />
        </button>
      </div>

      <h2 className="campus-place-title">{place.name}</h2>
      <p className="campus-place-subtitle">
        {floor.label} · {metadata.sector}
      </p>

      <dl className="campus-place-specs">
        <div className="campus-place-spec-row">
          <dt>
            <HomeIcon name="clock" />
            <span>Horario / disponibilidad</span>
          </dt>
          <dd>{metadata.schedule}</dd>
        </div>

        <div className="campus-place-spec-row">
          <dt>
            <HomeIcon name="campus" />
            <span>Capacidad y equipamiento</span>
          </dt>
          <dd>{metadata.capacityOrEquipment}</dd>
        </div>

        <div className="campus-place-spec-row">
          <dt>
            <HomeIcon name="compass" />
            <span>Acceso más cercano</span>
          </dt>
          <dd>{metadata.nearestAccess}</dd>
        </div>
      </dl>

      {hasOfficialSheet && onOpenOfficialSheet && (
        <button
          type="button"
          className="campus-place-secondary-btn"
          onClick={onOpenOfficialSheet}
        >
          Ver ficha oficial e información de contacto
        </button>
      )}

      <button
        type="button"
        className={`campus-place-copy-btn${copied ? ' is-copied' : ''}`}
        onClick={handleCopyLocation}
      >
        <HomeIcon name={copied ? 'check-circle' : 'copy'} />
        <span>{copied ? 'Ubicación copiada' : 'Copiar ubicación'}</span>
      </button>
    </aside>
  );
}
