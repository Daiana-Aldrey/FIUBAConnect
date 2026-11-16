export type CampusFloorId = 'subsuelo' | 'planta-baja' | 'piso-1' | 'piso-2' | 'piso-3' | 'piso-4' | 'piso-5';

export type CampusMapPlace = {
  id: string;
  name: string;
  category: 'aula' | 'departamento' | 'laboratorio' | 'servicio' | 'oficina';
  floor: CampusFloorId;
  position: { x: number; y: number };
  lineBreaks?: readonly number[];
  // Anchos tipográficos por renglón; no representan la superficie del recinto.
  lineWidths?: readonly number[];
  lineHeight?: number;
  labelSize?: 'compact' | 'small' | 'narrow' | 'tiny';
  fontSize?: number;
  queryOnly?: boolean;
  description?: string;
  hours?: string;
  url?: string;
  // Solo completar con un contorno comprobado. Una posición no es una región.
  region?: { path: string };
};

export type CampusFloorPlan = {
  id: CampusFloorId;
  label: string;
  image: string;
  sourceWidth: number;
  sourceHeight: number;
  bounds: { x: number; y: number; width: number; height: number };
  places: readonly CampusMapPlace[];
};
