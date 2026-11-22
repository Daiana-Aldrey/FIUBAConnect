import type { CampusFloorPlan, CampusMapPlace } from './campusMapTypes';
import {
  campusCategoryColors,
  campusCategoryLabels,
  campusPlaceGroup,
  normalizeCampusText,
} from './campusMapFilters';
import { departmentForPlace } from './campusDepartments';

export interface CampusPlaceMetadata {
  code: string | null;
  categoryLabel: string;
  categoryColor: string;
  sector: string;
  schedule: string;
  capacityOrEquipment: string;
  nearestAccess: string;
  copyText: string;
}

/** Extracts an alphanumeric room/lab code from a place name when available. */
export function extractPlaceCode(name: string): string | null {
  const aulaMatch = name.match(/\b(?:Aula|Sala|Box|Módulo|Modulo)\s+([A-Z]?\d+[A-Z]?)\b/i);
  if (aulaMatch) return aulaMatch[1].toUpperCase();

  const codeMatch = name.match(/\b([A-Z]\d{1,3}|\d{3}[A-Z]?)\b/);
  if (codeMatch) return codeMatch[1].toUpperCase();

  return null;
}

/** Infers the architectural wing/sector from SVG coordinates inside the floor bounds. */
export function placeSectorLabel(
  place: CampusMapPlace,
  bounds: CampusFloorPlan['bounds'],
): string {
  const rx = (place.position.x - bounds.x) / bounds.width;
  const ry = (place.position.y - bounds.y) / bounds.height;

  if (rx < 0.36) return 'Ala Independencia (Norte)';
  if (rx > 0.64) return 'Ala Chile (Sur)';
  if (ry > 0.64) return 'Sector Av. Paseo Colón';
  if (ry < 0.34) return 'Sector Azopardo';
  return 'Cuerpo Central';
}

/** Finds the closest elevator/staircase/hall reference on the current floor. */
export function nearestAccessLabel(
  place: CampusMapPlace,
  floor: CampusFloorPlan,
): string {
  const elevators = floor.places.filter(item =>
    normalizeCampusText(item.name).includes('ascensor'),
  );
  const halls = floor.places.filter(item =>
    normalizeCampusText(item.name).includes('hall'),
  );

  const rx = (place.position.x - floor.bounds.x) / floor.bounds.width;
  const closestElevator = elevators.reduce<CampusMapPlace | null>((best, candidate) => {
    if (!best) return candidate;
    const dBest = Math.hypot(best.position.x - place.position.x, best.position.y - place.position.y);
    const dCand = Math.hypot(candidate.position.x - place.position.x, candidate.position.y - place.position.y);
    return dCand < dBest ? candidate : best;
  }, null);

  if (closestElevator) {
    const dist = Math.hypot(
      closestElevator.position.x - place.position.x,
      closestElevator.position.y - place.position.y,
    );
    if (dist < floor.bounds.width * 0.28) {
      return 'Ascensores centrales y escalera principal';
    }
  }

  if (rx < 0.36) {
    return 'Escalera ala Av. Independencia (a pocos metros)';
  }
  if (rx > 0.64) {
    return 'Escalera ala Chile y núcleo de ascensores';
  }
  if (halls.length > 0) {
    return 'Hall central · Ascensores y escaleras';
  }
  return 'Núcleo central de ascensores y escaleras';
}

/** Returns clean contextual details (schedule, capacity/equipment, sector, nearest access). */
export function getPlaceMetadata(
  place: CampusMapPlace,
  floor: CampusFloorPlan,
): CampusPlaceMetadata {
  const group = campusPlaceGroup(place);
  const categoryLabel = campusCategoryLabels[group];
  const categoryColor = campusCategoryColors[group];
  const code = extractPlaceCode(place.name);
  const sector = placeSectorLabel(place, floor.bounds);
  const nearestAccess = nearestAccessLabel(place, floor);
  const department = departmentForPlace(place.id);
  const normalized = normalizeCampusText(place.name);

  let schedule = place.hours ?? 'Lunes a viernes · 08:00 a 22:00 hs';
  if (!place.hours && department?.horarioAtencion) {
    schedule = department.horarioAtencion;
  } else if (!place.hours && normalized.includes('biblioteca')) {
    schedule = 'Lunes a viernes · 09:00 a 21:00 hs';
  } else if (!place.hours && normalized.includes('comedor')) {
    schedule = 'Lunes a viernes · 08:00 a 20:30 hs';
  } else if (!place.hours && group === 'departamento') {
    schedule = 'Lunes a viernes · 10:00 a 18:00 hs';
  }

  let capacityOrEquipment = place.description ?? '';
  if (!capacityOrEquipment) {
    if (group === 'aula') {
      capacityOrEquipment = normalized.includes('magna') || normalized.includes('salon')
        ? 'Capacidad amplia · Proyector y sistema de audio'
        : 'Pizarra, proyector multimedia y bancos universitarios';
    } else if (group === 'laboratorio') {
      capacityOrEquipment = 'Equipamiento experimental y puestos de trabajo técnicos';
    } else if (group === 'departamento') {
      capacityOrEquipment = 'Atención docente, gestión académica e investigación';
    } else if (group === 'comunes') {
      capacityOrEquipment = 'Mesas grupales, enchufes y conectividad Wi-Fi FIUBA';
    } else if (normalized.includes('biblioteca')) {
      capacityOrEquipment = 'Sala de lectura silenciosa, préstamo y boxes de estudio';
    } else if (normalized.includes('comedor')) {
      capacityOrEquipment = 'Mesas comunitarias, microondas y servicio de cantina';
    } else if (normalized.includes('bano')) {
      capacityOrEquipment = 'Sanitarios accesibles en este nivel';
    } else {
      capacityOrEquipment = 'Espacio operativo de Sede Paseo Colón';
    }
  }

  const copyParts = [
    place.name,
    `Sede Paseo Colón · ${floor.label} · ${sector}`,
    `Acceso cercano: ${nearestAccess}`,
  ];

  return {
    code,
    categoryLabel,
    categoryColor,
    sector,
    schedule,
    capacityOrEquipment,
    nearestAccess,
    copyText: copyParts.join(' — '),
  };
}

/** Identifies secondary labels that should declutter overview zoom (<= 100%). */
export function isSecondaryMapLabel(place: CampusMapPlace): boolean {
  if (place.queryOnly) return true;
  const normalized = normalizeCampusText(place.name);
  if (
    normalized === 'deposito' ||
    normalized === 'deposito general' ||
    normalized.startsWith('deposito ') ||
    normalized === 'oficina' ||
    /^oficina\s+[a-z0-9]+$/.test(normalized) ||
    normalized === 'duchas'
  ) {
    return true;
  }
  return false;
}

const naturalCollator = new Intl.Collator('es', {
  numeric: true,
  sensitivity: 'base',
});

/** Computes sort key components so classroom codes (E1, E2, 100, 200) order naturally. */
export function compareCampusSearchNames(
  aName: string,
  bName: string,
  normalizedQuery: string,
  aDirectMatch: boolean,
  bDirectMatch: boolean,
): number {
  if (aDirectMatch !== bDirectMatch) return aDirectMatch ? -1 : 1;

  const aNormName = normalizeCampusText(aName);
  const bNormName = normalizeCampusText(bName);
  const aCode = normalizeCampusText(extractPlaceCode(aName) ?? '');
  const bCode = normalizeCampusText(extractPlaceCode(bName) ?? '');

  const rank = (normName: string, normCode: string): number => {
    if (normCode && normCode.startsWith(normalizedQuery)) return 0;
    if (normName.startsWith(normalizedQuery)) return 1;
    if (normName.includes(` ${normalizedQuery}`)) return 2;
    return 3;
  };

  const tierDiff = rank(aNormName, aCode) - rank(bNormName, bCode);
  if (tierDiff !== 0) return tierDiff;

  // Cuando ambos coinciden por prefijo de código (ej. E1, E10, E11), ordenar por código natural.
  if (aCode && bCode && rank(aNormName, aCode) === 0 && rank(bNormName, bCode) === 0) {
    const codeOrder = naturalCollator.compare(aCode, bCode);
    if (codeOrder !== 0) return codeOrder;
  }

  return naturalCollator.compare(aName, bName);
}
