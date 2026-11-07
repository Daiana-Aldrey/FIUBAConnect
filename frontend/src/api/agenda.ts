import { csrfHeaders } from './csrf';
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

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, { credentials: 'include', ...init });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.errors?.[0]?.message || `No se pudo completar la operación (HTTP ${response.status}).`);
  }
  return response.status === 204 ? (undefined as T) : response.json();
}

export function fetchAcademicEvents(year: number): Promise<AgendaEvent[]> {
  return request(`/api/academic-events?year=${year}`);
}

/** Charlas, talleres y actividades activas, en orden cronológico. */
export function fetchOpportunities(query: string, category: OpportunityCategory | null, signal?: AbortSignal): Promise<AgendaEvent[]> {
  const params = new URLSearchParams();
  if (query.trim()) params.set('q', query.trim());
  if (category) params.set('category', category);
  const suffix = params.toString() ? `?${params}` : '';
  return request(`/api/academic-events/opportunities${suffix}`, { signal });
}

export function fetchAgenda(): Promise<AgendaEvent[]> {
  return request('/api/agenda');
}

export function addAgendaEvent(data: Partial<AgendaEvent>): Promise<AgendaEvent> {
  return request('/api/agenda', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...csrfHeaders() },
    body: JSON.stringify(data),
  });
}

export function updateAgendaEvent(id: number, data: Partial<AgendaEvent>): Promise<AgendaEvent> {
  return request(`/api/agenda/${id}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json', ...csrfHeaders() },
    body: JSON.stringify(data),
  });
}

export function deleteAgendaEvent(id: number): Promise<void> {
  return request(`/api/agenda/${id}`, { method: 'DELETE', headers: csrfHeaders() });
}
