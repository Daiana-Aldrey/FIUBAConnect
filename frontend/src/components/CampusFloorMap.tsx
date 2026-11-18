import { useRef, useState, type PointerEvent } from 'react';
import { campusCategoryColors, campusPlaceGroup, isCampusBathroom, type CampusCategoryFilter, type CampusQuickLinkId } from '../data/campusMapFilters';
import type { CampusFloorPlan, CampusMapPlace } from '../data/campusMapTypes';

const maxZoom = 8;
const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));
const noCategories: readonly CampusCategoryFilter[] = [];

type CampusFloorMapProps = {
  floor: CampusFloorPlan;
  activeCategories?: readonly CampusCategoryFilter[];
  selectedPlaceId?: string | null;
  quickHighlight?: CampusQuickLinkId | null;
  onSelectPlace?: (placeId: string) => void;
};

export default function CampusFloorMap({
  floor,
  activeCategories = noCategories,
  selectedPlaceId = null,
  quickHighlight = null,
  onSelectPlace,
}: CampusFloorMapProps) {
  const { bounds } = floor;
  const [zoom, setZoom] = useState(1);
  // Centro relativo: conserva la vista manual entre plantas de distinto tamaño.
  const [center, setCenter] = useState({ x: .5, y: .5 });
  function isHighlighted(place: CampusMapPlace): boolean {
    if (selectedPlaceId) return selectedPlaceId === place.id;
    if (quickHighlight === 'banos') return isCampusBathroom(place);
    return activeCategories.some(category => category === campusPlaceGroup(place));
  }
  const drag = useRef<{ id: number; floorId: string; clientX: number; clientY: number; x: number; y: number } | null>(null);
  const width = bounds.width / zoom;
  const height = bounds.height / zoom;
  const x = clamp(bounds.x + center.x * bounds.width - width / 2, bounds.x, bounds.x + bounds.width - width);
  const y = clamp(bounds.y + center.y * bounds.height - height / 2, bounds.y, bounds.y + bounds.height - height);

  function moveTo(nextX: number, nextY: number) {
    setCenter({
      x: (clamp(nextX, bounds.x, bounds.x + bounds.width - width) + width / 2 - bounds.x) / bounds.width,
      y: (clamp(nextY, bounds.y, bounds.y + bounds.height - height) + height / 2 - bounds.y) / bounds.height,
    });
  }

  function endDrag(event: PointerEvent<SVGSVGElement>) {
    if (drag.current?.id !== event.pointerId) return;
    drag.current = null;
    if (event.currentTarget.hasPointerCapture(event.pointerId)) {
      event.currentTarget.releasePointerCapture(event.pointerId);
    }
  }

  return (
    <>
      <div className="campus-map-zoom" role="group" aria-label="Ampliación del plano">
        <button type="button" className="btn btn--secondary" aria-label="Alejar plano" aria-controls="campus-floor-map" disabled={zoom === 1} onClick={() => setZoom(value => value - 1)}>−</button>
        <output aria-live="polite" aria-label="Ampliación">{zoom * 100}%</output>
        <button type="button" className="btn btn--secondary" aria-label="Ampliar plano" aria-controls="campus-floor-map" disabled={zoom === maxZoom} onClick={() => setZoom(value => value + 1)}>+</button>
        <button type="button" className="btn btn--secondary" aria-controls="campus-floor-map" disabled={zoom === 1} onClick={() => { setZoom(1); setCenter({ x: .5, y: .5 }); }}>Vista completa</button>
      </div>
      <svg
        id="campus-floor-map"
        className="campus-map-svg"
        viewBox={`${x} ${y} ${width} ${height}`}
        width={bounds.width}
        height={bounds.height}
        preserveAspectRatio="xMidYMid meet"
        role="group"
        aria-labelledby="campus-floor-title campus-floor-description"
        tabIndex={0}
        data-zoomed={zoom > 1}
        onPointerDown={event => {
          if (zoom === 1 || !event.isPrimary || event.button !== 0) return;
          drag.current = { id: event.pointerId, floorId: floor.id, clientX: event.clientX, clientY: event.clientY, x, y };
          event.currentTarget.setPointerCapture(event.pointerId);
        }}
        onPointerMove={event => {
          const start = drag.current;
          if (!start || start.id !== event.pointerId || start.floorId !== floor.id) return;
          const rect = event.currentTarget.getBoundingClientRect();
          moveTo(start.x - (event.clientX - start.clientX) * width / rect.width, start.y - (event.clientY - start.clientY) * height / rect.height);
        }}
        onPointerUp={endDrag}
        onPointerCancel={endDrag}
        onLostPointerCapture={() => { drag.current = null; }}
        onKeyDown={event => {
          if (zoom === 1) return;
          const steps: Record<string, [number, number]> = {
            ArrowLeft: [-width / 10, 0], ArrowRight: [width / 10, 0],
            ArrowUp: [0, -height / 10], ArrowDown: [0, height / 10],
          };
          const step = steps[event.key];
          if (!step) return;
          event.preventDefault();
          moveTo(x + step[0], y + step[1]);
        }}
      >
        <title id="campus-floor-title">{floor.label} de la sede Paseo Colón</title>
        <desc id="campus-floor-description">
          Plano arquitectónico con etiquetas de {floor.places.map(place => place.name).join(', ')}.
        </desc>
        <g className="campus-map-highlights" aria-hidden="true">
          {floor.places.map(place => {
            const path = place.region?.path.trim();
            if (!path || !isHighlighted(place)) return null;
            const selected = selectedPlaceId === place.id;
            const group = campusPlaceGroup(place);
            const color = quickHighlight === 'banos'
              ? '#38a6cd'
              : campusCategoryColors[group];
            // Las ubicaciones sin contorno conservan etiqueta y búsqueda, sin relleno aproximado.
            return (
              <path key={place.id} d={path} fillRule="evenodd"
                    data-highlight-id={place.id} data-highlight-kind="region"
                    className="campus-map-place-highlight"
                    fill={color} fillOpacity={group === 'departamento' ? (selected ? 0.25 : 0.18) : (selected ? 0.40 : 0.32)}
                    stroke={color} strokeWidth={group === 'departamento' ? (selected ? 1.2 : 0.8) : (selected ? 2 : 1)}
                    pointerEvents="none" />
            );
          })}
        </g>
        <image
          href={floor.image}
          x={0}
          y={0}
          width={floor.sourceWidth}
          height={floor.sourceHeight}
          aria-hidden="true"
        />
        <g className="campus-map-department-areas">
          {floor.places.filter(place => place.category === 'departamento' && !place.queryOnly && place.region?.path.trim()).map(place => (
            <path key={place.id} d={place.region!.path} fillRule="evenodd"
                  className="campus-map-department-area" data-department-area={place.id}
                  role="button" tabIndex={0} aria-label={`Información de ${place.name}`}
                  onPointerDown={event => event.stopPropagation()}
                  onClick={() => onSelectPlace?.(place.id)}
                  onKeyDown={event => {
                    if (event.key === 'Enter' || event.key === ' ') {
                      event.preventDefault();
                      event.stopPropagation();
                      onSelectPlace?.(place.id);
                    }
                  }} />
          ))}
        </g>
        <g className="campus-map-labels">
          {floor.places.filter(place => !place.queryOnly || /^Ba[ñn]os?\b/i.test(place.name)).map(place => {
            const isBathroom = /^Ba[ñn]os?\b/i.test(place.name);
            const lines: string[] = [];
            place.name.split(' ').forEach((word, index) => {
              if (index === 0 || (isBathroom ? index === 2 : place.lineBreaks?.includes(index))) lines.push(word);
              else lines[lines.length - 1] += ` ${word}`;
            });
            return (
              <text
                key={place.id}
                data-place-id={place.id}
                data-category={place.category}
                data-floor={place.floor}
                className={`campus-map-label${place.labelSize ? ` campus-map-label--${place.labelSize}` : ''}`}
                x={place.position.x}
                y={place.position.y}
                style={isBathroom ? { fontSize: Math.min(place.fontSize ?? 7.5, 7.5) } : place.fontSize ? { fontSize: place.fontSize } : undefined}
                aria-label={`Seleccionar ${place.name}`}
                role="button"
                tabIndex={0}
                data-selected={selectedPlaceId === place.id}
                data-highlighted={isHighlighted(place)}
                onPointerDown={event => event.stopPropagation()}
                onClick={() => onSelectPlace?.(place.id)}
                onKeyDown={event => {
                  if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault();
                    event.stopPropagation();
                    onSelectPlace?.(place.id);
                  }
                }}
              >
                {lines.map((line, index) => (
                  <tspan key={index} x={place.position.x}
                         textLength={place.lineWidths?.[index]} lengthAdjust="spacingAndGlyphs"
                         dy={`${index === 0 ? -(lines.length - 1) * (place.lineHeight ?? 1.2) / 2 : (place.lineHeight ?? 1.2)}em`}>{line}</tspan>
                ))}
              </text>
            );
          })}
        </g>
      </svg>
    </>
  );
}
