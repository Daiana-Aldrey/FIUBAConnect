export type InterestId =
  | 'DEPORTES'
  | 'PROYECTOS'
  | 'TUTORIAS'
  | 'DESARROLLO'
  | 'INVESTIGACION'
  | 'CULTURA'
  | 'EMPRENDIMIENTOS'
  | 'IDIOMAS';

export const INTERESTS: { id: InterestId; label: string }[] = [
  { id: 'DEPORTES', label: 'Deportes' },
  { id: 'PROYECTOS', label: 'Proyectos' },
  { id: 'TUTORIAS', label: 'Tutorías' },
  { id: 'DESARROLLO', label: 'Desarrollo' },
  { id: 'INVESTIGACION', label: 'Investigación' },
  { id: 'CULTURA', label: 'Cultura' },
  { id: 'EMPRENDIMIENTOS', label: 'Emprendimientos' },
  { id: 'IDIOMAS', label: 'Idiomas' },
];

export const MIN_INTERESTS = 2;

export type CampusId = 'PASEO_COLON' | 'LAS_HERAS';

export const CAMPUSES: { id: CampusId; label: string }[] = [
  { id: 'PASEO_COLON', label: 'Paseo Colón' },
  { id: 'LAS_HERAS', label: 'Las Heras' },
];

export type ShiftId = 'MANANA' | 'TARDE' | 'NOCHE';

export const SHIFTS: { id: ShiftId; label: string }[] = [
  { id: 'MANANA', label: 'Mañana' },
  { id: 'TARDE', label: 'Tarde' },
  { id: 'NOCHE', label: 'Noche' },
];

export interface OnboardingPreferences {
  interests: InterestId[];
  campus: CampusId;
  shift: ShiftId;
}
