import { http } from './http';
export interface AgendaEvent {
  id: number;
  title: string;
  description: string;
  startDate: string;
  endDate: string;
  // "HH:mm:ss"; null si el evento dura todo el día
  startTime: string | null;
  endTime: string | null;
  category: string;
  color: string;
  academicEventId: number | null;
  // Lugar del evento académico; null en eventos personales
  location: string | null;
}

export type OpportunityCategory = 'CHARLAS' | 'TALLERES' | 'ACTIVIDADES';

export function fetchAcademicEvents(year: number): Promise<AgendaEvent[]> {
  return http.get(`/api/academic-events?year=${year}`);
}

/** Charlas, talleres y actividades activas, en orden cronológico. */
export function fetchOpportunities(query: string, category: OpportunityCategory | null, signal?: AbortSignal): Promise<AgendaEvent[]> {
  const params = new URLSearchParams();
  if (query.trim()) params.set('q', query.trim());
  if (category) params.set('category', category);
  const suffix = params.toString() ? `?${params}` : '';
  return http.get(`/api/academic-events/opportunities${suffix}`, { signal });
}

export function fetchAgenda(): Promise<AgendaEvent[]> {
  return http.get('/api/agenda');
}

export function addAgendaEvent(data: Partial<AgendaEvent>): Promise<AgendaEvent> {
  return http.post('/api/agenda', data);
}

export function updateAgendaEvent(id: number, data: Partial<AgendaEvent>): Promise<AgendaEvent> {
  return http.patch(`/api/agenda/${id}`, data);
}

/**
 * Reemplaza en una sola transacción todos los bloques de cursada (categoría CURSADA) del usuario
 * por los del plan elegido en el Planificador.
 */
export function replaceSchedulePlan(events: Partial<AgendaEvent>[]): Promise<AgendaEvent[]> {
  return http.put('/api/agenda/schedule-plan', { events });
}

export function deleteAgendaEvent(id: number): Promise<void> {
  return http.delete(`/api/agenda/${id}`);
}
