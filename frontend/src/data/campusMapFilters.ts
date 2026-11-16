import type { CampusMapPlace } from './campusMapTypes';

export type CampusPlaceGroup = CampusMapPlace['category'] | 'comunes';
export type CampusCategoryFilter = Exclude<CampusPlaceGroup, 'oficina'>;
export type CampusFilter = 'todos' | CampusCategoryFilter;

export const campusCategoryColors: Record<CampusPlaceGroup, string> = {
  aula: '#2563eb', laboratorio: '#16a34a', departamento: '#d97706',
  oficina: '#64748b', comunes: '#0891b2', servicio: '#7c3aed',
};

export const campusCategoryLabels: Record<CampusPlaceGroup, string> = {
  aula: 'Aulas', laboratorio: 'Laboratorios', departamento: 'Departamentos',
  oficina: 'Oficinas', comunes: 'Espacios comunes', servicio: 'Servicios',
};

export const campusFilterOptions: { id: CampusFilter; label: string; color: string }[] = [
  { id: 'todos', label: 'Todos', color: '#64748b' },
  ...(['aula', 'laboratorio', 'departamento', 'comunes', 'servicio'] as const)
    .map(id => ({ id, label: campusCategoryLabels[id], color: campusCategoryColors[id] })),
];

export function normalizeCampusText(value: string): string {
  return value.normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .trim();
}

export function campusPlaceGroup(place: CampusMapPlace): CampusPlaceGroup {
  if (place.category === 'oficina') return 'oficina';
  if (place.category === 'departamento') return 'departamento';
  if (place.category === 'laboratorio') return 'laboratorio';

  const name = normalizeCampusText(place.name);
  if (name.includes('aula magna')) return 'comunes';
  if (place.category === 'servicio' &&
      /biblioteca|comedor|hall|patio|salon|jardin maternal|espacio de estudio|sala de estudio/.test(name)) {
    return 'comunes';
  }
  return place.category;
}

export function isCampusBathroom(place: CampusMapPlace): boolean {
  return place.category === 'servicio' && /^banos?\b/.test(normalizeCampusText(place.name));
}

export function matchesCampusSearch(place: CampusMapPlace, query: string): boolean {
  // Alias de búsqueda para un registro existente: no renombra Sala de Reuniones.
  const aliases = place.id === 'planta-baja-oficina-del-decano' ? ['decanato'] : [];
  return [place.name, ...aliases].some(name => normalizeCampusText(name).includes(query));
}

export type CampusQuickLinkId = 'biblioteca' | 'comedor' | 'banos' | 'salon-actos' | 'salon-polideportivo';

export const campusQuickLinks: {
  id: CampusQuickLinkId;
  label: string;
  placeId?: string;
}[] = [
  { id: 'biblioteca', label: 'Biblioteca', placeId: 'piso-3-biblioteca' },
  { id: 'comedor', label: 'Comedor', placeId: 'subsuelo-comedor' },
  { id: 'banos', label: 'Baños' },
  { id: 'salon-actos', label: 'Salón de Actos', placeId: 'planta-baja-salon-de-actos' },
  { id: 'salon-polideportivo', label: 'Salón Polideportivo', placeId: 'planta-baja-salon-polideportivo' },
];
