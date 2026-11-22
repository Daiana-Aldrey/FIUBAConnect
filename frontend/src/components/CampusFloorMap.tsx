import { useEffect, useRef, useState, type PointerEvent } from 'react';
import {
  campusCategoryColors,
  campusPlaceGroup,
  isCampusBathroom,
  type CampusCategoryFilter,
  type CampusQuickLinkId,
} from '../data/campusMapFilters';
import type { CampusFloorPlan, CampusMapPlace } from '../data/campusMapTypes';
import { isSecondaryMapLabel } from '../data/campusPlaceDetails';

const MAX_ZOOM = 6;
const ZOOM_STEP = 0.25;
const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));
const roundZoom = (value: number) => Math.round(value * 100) / 100;
const noCategories: readonly CampusCategoryFilter[] = [];

export type CampusMapFocusTarget = {
  floorId: string;
  placeId: string;
  x: number;
  y: number;
  zoom?: number;
  key: number;
};

type CampusFloorMapProps = {
  floor: CampusFloorPlan;
  activeCategories?: readonly CampusCategoryFilter[];
  selectedPlaceId?: string | null;
  quickHighlight?: CampusQuickLinkId | null;
  focusTarget?: CampusMapFocusTarget | null;
  onSelectPlace?: (placeId: string) => void;
  onResetFocus?: () => void;
};

export default function CampusFloorMap({
  floor,
  activeCategories = noCategories,
  selectedPlaceId = null,
  quickHighlight = null,
  focusTarget = null,
  onSelectPlace,
  onResetFocus,
}: CampusFloorMapProps) {
  const { bounds } = floor;
  const [zoom, setZoom] = useState(1);
  // Centro relativo: conserva la vista manual entre plantas de distinto tamaño.
  const [center, setCenter] = useState({ x: 0.5, y: 0.5 });
  const svgRef = useRef<SVGSVGElement | null>(null);
  const lastFocusKeyRef = useRef<number>(0);
  const lastFloorIdRef = useRef<string>(floor.id);
  const drag = useRef<{
    id: number;
    floorId: string;
    clientX: number;
    clientY: number;
    x: number;
    y: number;
  } | null>(null);

  const hasFilter = activeCategories.length > 0 || quickHighlight === 'banos';

  function matchesFilter(place: CampusMapPlace): boolean {
    if (quickHighlight === 'banos' && isCampusBathroom(place)) return true;
    return activeCategories.some(category => category === campusPlaceGroup(place));
  }

  function isHighlighted(place: CampusMapPlace): boolean {
    if (selectedPlaceId === place.id) return true;
    return matchesFilter(place);
  }

  function shouldPulse(place: CampusMapPlace): boolean {
    if (selectedPlaceId === place.id) return true;
    if (quickHighlight === 'banos' && isCampusBathroom(place)) return true;
    return false;
  }

  // Sincroniza vista al cambiar de piso o enfocar un ambiente puntual (sin acumular zoom al navegar niveles).
  useEffect(() => {
    const floorChanged = lastFloorIdRef.current !== floor.id;
    lastFloorIdRef.current = floor.id;

    const hasPendingFocus =
      focusTarget !== null &&
      focusTarget.floorId === floor.id &&
      focusTarget.key !== lastFocusKeyRef.current;

    if (hasPendingFocus && focusTarget) {
      lastFocusKeyRef.current = focusTarget.key;
      const relX = clamp((focusTarget.x - bounds.x) / bounds.width, 0, 1);
      const relY = clamp((focusTarget.y - bounds.y) / bounds.height, 0, 1);
      const nextZoom = focusTarget.zoom ?? 2.25;
      setZoom(prev => clamp(floorChanged ? nextZoom : Math.max(prev, nextZoom), 1, MAX_ZOOM));
      setCenter({ x: relX, y: relY });
      return;
    }

    if (floorChanged) {
      setZoom(1);
      setCenter({ x: 0.5, y: 0.5 });
    }
  }, [floor.id, focusTarget, bounds.x, bounds.y, bounds.width, bounds.height]);

  // Zoom fluido con la rueda del mouse dentro del plano sin desplazar la página.
  useEffect(() => {
    const svg = svgRef.current;
    if (!svg) return;

    function handleWheel(event: WheelEvent) {
      if (event.deltaY === 0) return;
      event.preventDefault();
      const factor = event.deltaY < 0 ? 1.15 : 1 / 1.15;
      setZoom(prev => {
        const next = roundZoom(clamp(prev * factor, 1, MAX_ZOOM));
        if (Math.abs(next - 1) < 0.04) return 1;
        return next;
      });
    }

    svg.addEventListener('wheel', handleWheel, { passive: false });
    return () => svg.removeEventListener('wheel', handleWheel);
  }, []);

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

  function handleCenterView() {
    if (selectedPlaceId) {
      const target = floor.places.find(item => item.id === selectedPlaceId);
      if (target) {
        setCenter({
          x: clamp((target.position.x - bounds.x) / bounds.width, 0, 1),
          y: clamp((target.position.y - bounds.y) / bounds.height, 0, 1),
        });
        if (zoom <= 1) {
          setZoom(2);
        }
        return;
      }
    }
    setCenter({ x: 0.5, y: 0.5 });
  }

  function handleResetView() {
    setZoom(1);
    setCenter({ x: 0.5, y: 0.5 });
    onResetFocus?.();
  }

  const zoomPercent = Math.round(zoom * 100);
  const isOverviewZoom = zoom <= 1.05;

  return (
    <>
      <svg
        ref={svgRef}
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
          if (zoom <= 1 || !event.isPrimary || event.button !== 0) return;
          drag.current = { id: event.pointerId, floorId: floor.id, clientX: event.clientX, clientY: event.clientY, x, y };
          event.currentTarget.setPointerCapture(event.pointerId);
        }}
        onPointerMove={event => {
          const start = drag.current;
          if (!start || start.id !== event.pointerId || start.floorId !== floor.id) return;
          const rect = event.currentTarget.getBoundingClientRect();
          moveTo(
            start.x - ((event.clientX - start.clientX) * width) / rect.width,
            start.y - ((event.clientY - start.clientY) * height) / rect.height,
          );
        }}
        onPointerUp={endDrag}
        onPointerCancel={endDrag}
        onLostPointerCapture={() => {
          drag.current = null;
        }}
        onKeyDown={event => {
          if (zoom <= 1) return;
          const steps: Record<string, [number, number]> = {
            ArrowLeft: [-width / 10, 0],
            ArrowRight: [width / 10, 0],
            ArrowUp: [0, -height / 10],
            ArrowDown: [0, height / 10],
          };
          const step = steps[event.key];
          if (!step) return;
          event.preventDefault();
          moveTo(x + step[0], y + step[1]);
        }}
      >
        <title id="campus-floor-title">{floor.label} de la sede Paseo Colón</title>
        <desc id="campus-floor-description">
          Plano arquitectónico real de {floor.label} con espacios: {floor.places.map(place => place.name).join(', ')}.
        </desc>

        <image
          href={floor.image}
          x={0}
          y={0}
          width={floor.sourceWidth}
          height={floor.sourceHeight}
          className={hasFilter ? 'campus-map-base-image is-filtered' : 'campus-map-base-image'}
          aria-hidden="true"
        />

        <g className="campus-map-highlights" aria-hidden="true">
          {floor.places.map(place => {
            const path = place.region?.path.trim();
            if (!path || !isHighlighted(place)) return null;
            const selected = selectedPlaceId === place.id;
            const group = campusPlaceGroup(place);
            const color = quickHighlight === 'banos' && isCampusBathroom(place)
              ? '#06B6D4'
              : campusCategoryColors[group];
            return (
              <path
                key={place.id}
                d={path}
                fillRule="evenodd"
                data-highlight-id={place.id}
                data-highlight-kind="region"
                className="campus-map-place-highlight"
                fill={color}
                fillOpacity={group === 'departamento' ? (selected ? 0.24 : 0.16) : (selected ? 0.34 : 0.24)}
                stroke={color}
                strokeWidth={selected ? 2.1 : 1.15}
                pointerEvents="none"
              />
            );
          })}
        </g>

        <g className="campus-map-interactive-areas">
          {floor.places
            .filter(place => !place.queryOnly && place.region?.path.trim())
            .map(place => (
              <path
                key={place.id}
                d={place.region!.path}
                fillRule="evenodd"
                className={
                  place.category === 'departamento'
                    ? 'campus-map-department-area'
                    : 'campus-map-place-area'
                }
                data-department-area={place.category === 'departamento' ? place.id : undefined}
                role="button"
                tabIndex={-1}
                aria-label={`Seleccionar ${place.name}`}
                onPointerDown={event => event.stopPropagation()}
                onClick={() => onSelectPlace?.(place.id)}
              />
            ))}
        </g>

        <g className="campus-map-pulse-rings" aria-hidden="true">
          {floor.places.filter(shouldPulse).map(place => {
            const color = quickHighlight === 'banos' && isCampusBathroom(place)
              ? '#06B6D4'
              : campusCategoryColors[campusPlaceGroup(place)];
            return (
              <g key={`pulse-${place.id}`} className="campus-map-pulse-group">
                <circle
                  className="campus-map-pulse-wave"
                  cx={place.position.x}
                  cy={place.position.y}
                  r={18 / Math.sqrt(zoom)}
                  stroke={color}
                />
                <circle
                  className="campus-map-pulse-dot"
                  cx={place.position.x}
                  cy={place.position.y}
                  r={6.5 / Math.sqrt(zoom)}
                  fill={color}
                />
              </g>
            );
          })}
        </g>

        <g className="campus-map-labels">
          {floor.places
            .filter(place => !place.queryOnly || /^Ba[ñn]os?\b/i.test(place.name))
            .map(place => {
              const isBathroom = /^Ba[ñn]os?\b/i.test(place.name);
              const highlighted = isHighlighted(place);
              const dimmed = hasFilter && !highlighted;
              const secondaryHidden =
                isOverviewZoom && !highlighted && isSecondaryMapLabel(place);

              const lines: string[] = [];
              place.name.split(' ').forEach((word, index) => {
                if (index === 0 || (isBathroom ? index === 2 : place.lineBreaks?.includes(index))) {
                  lines.push(word);
                } else {
                  lines[lines.length - 1] += ` ${word}`;
                }
              });

              const classes = [
                'campus-map-label',
                place.labelSize ? `campus-map-label--${place.labelSize}` : '',
                secondaryHidden ? 'is-secondary-hidden' : '',
              ]
                .filter(Boolean)
                .join(' ');

              return (
                <text
                  key={place.id}
                  data-place-id={place.id}
                  data-category={place.category}
                  data-floor={place.floor}
                  data-selected={selectedPlaceId === place.id}
                  data-highlighted={highlighted}
                  data-dimmed={dimmed}
                  className={classes}
                  x={place.position.x}
                  y={place.position.y}
                  style={
                    isBathroom
                      ? { fontSize: Math.min(place.fontSize ?? 7.5, 7.5) }
                      : place.fontSize
                        ? { fontSize: place.fontSize }
                        : undefined
                  }
                  aria-label={`Seleccionar ${place.name}`}
                  role="button"
                  tabIndex={secondaryHidden ? -1 : 0}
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
                    <tspan
                      key={index}
                      x={place.position.x}
                      textLength={place.lineWidths?.[index]}
                      lengthAdjust="spacingAndGlyphs"
                      dy={`${
                        index === 0
                          ? (-(lines.length - 1) * (place.lineHeight ?? 1.2)) / 2
                          : (place.lineHeight ?? 1.2)
                      }em`}
                    >
                      {line}
                    </tspan>
                  ))}
                </text>
              );
            })}
        </g>
      </svg>

      <div className="campus-map-zoom-pill" role="group" aria-label="Controles de zoom del plano">
        <button
          type="button"
          className="campus-map-zoom-btn"
          aria-label="Alejar plano"
          aria-controls="campus-floor-map"
          disabled={zoom <= 1}
          onClick={() => setZoom(prev => clamp(roundZoom(prev - ZOOM_STEP), 1, MAX_ZOOM))}
        >
          −
        </button>
        <output className="campus-map-zoom-readout" aria-live="polite" aria-label="Nivel de zoom">
          {zoomPercent}%
        </output>
        <button
          type="button"
          className="campus-map-zoom-btn"
          aria-label="Ampliar plano"
          aria-controls="campus-floor-map"
          disabled={zoom >= MAX_ZOOM}
          onClick={() => setZoom(prev => clamp(roundZoom(prev + ZOOM_STEP), 1, MAX_ZOOM))}
        >
          +
        </button>
        <span className="campus-map-zoom-divider" aria-hidden="true" />
        <button
          type="button"
          className="campus-map-zoom-text-btn"
          aria-controls="campus-floor-map"
          disabled={
            !selectedPlaceId &&
            (zoom <= 1 || (Math.abs(center.x - 0.5) < 0.005 && Math.abs(center.y - 0.5) < 0.005))
          }
          onClick={handleCenterView}
        >
          Centrar
        </button>
        <button
          type="button"
          className="campus-map-zoom-text-btn"
          aria-controls="campus-floor-map"
          disabled={
            zoom <= 1 &&
            Math.abs(center.x - 0.5) < 0.005 &&
            Math.abs(center.y - 0.5) < 0.005
          }
          onClick={handleResetView}
        >
          Vista completa
        </button>
      </div>
    </>
  );
}
