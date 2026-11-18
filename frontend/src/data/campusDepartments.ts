import departmentData from './campusDepartments.json';
import { campusFloors } from './campusFloors';
import { normalizeCampusText } from './campusMapFilters';
import type { CampusFloorId } from './campusMapTypes';

type CampusSiteId = 'paseo-colon' | 'las-heras' | 'ciudad-universitaria';

export type CampusDepartment = {
  id: string;
  name: string;
  officialName?: string;
  kind: 'departamento' | 'servicio-institucional';
  sede: CampusSiteId;
  piso: CampusFloorId | null;
  ubicacionExactaConocida: boolean;
  placeId?: string;
  fuenteOficial: string;
  telefonos?: readonly string[];
  correos?: readonly string[];
  horarioAtencion?: string;
  sinonimosBusqueda?: readonly string[];
};

export const campusSites = {
  'paseo-colon': { label: 'Sede Paseo Colón', address: 'Av. Paseo Colón 850, Buenos Aires' },
  'las-heras': { label: 'Sede Las Heras', address: 'Av. Las Heras 2214, Buenos Aires' },
  'ciudad-universitaria': { label: 'Ciudad Universitaria', address: 'Int. Güiraldes 2160, Buenos Aires' },
} satisfies Record<CampusSiteId, { label: string; address: string }>;

export const campusDepartments: readonly CampusDepartment[] = departmentData.map(entry => ({
  ...entry,
  kind: entry.kind as CampusDepartment['kind'],
  sede: entry.sede as CampusSiteId,
  piso: entry.piso as CampusFloorId | null,
}));

const departmentsByPlace = new Map(campusDepartments
  .filter(entry => entry.placeId)
  .map(entry => [entry.placeId!, entry]));

export function departmentForPlace(placeId: string): CampusDepartment | undefined {
  return departmentsByPlace.get(placeId);
}

export function departmentLocationLabel(entry: CampusDepartment): string {
  const floorLabel = campusFloors.find(floor => floor.id === entry.piso)?.label;
  return [campusSites[entry.sede].label, floorLabel].filter(Boolean).join(' · ');
}

export function matchesDepartmentSearch(entry: CampusDepartment, query: string): boolean {
  return [entry.name, entry.officialName, ...(entry.sinonimosBusqueda ?? [])]
    .some(name => name && normalizeCampusText(name).includes(query));
}
