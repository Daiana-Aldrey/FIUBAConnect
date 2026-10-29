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
}

function csrfHeaders(): HeadersInit {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? { 'X-XSRF-TOKEN': decodeURIComponent(match[1]) } : {};
}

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
