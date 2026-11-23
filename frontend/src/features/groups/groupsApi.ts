import { csrfHeaders } from '../../api/csrf';

export interface GroupMember { userId: number; name: string; avatarUrl: string | null }
export interface WorkGroup { id: number; members: GroupMember[]; memberCount: number; capacity: number; proposal: string; availability?: string; mine: boolean; subject?: string; commission?: string; semester?: number; year?: number }
export type JoinStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';
interface RequestCourse { subject: string; commission: string; professors: string[]; year: number; semester: number }
export interface JoinRequest { course: RequestCourse; id: number; groupId: number; proposal: string; full: boolean; applicantId: number; applicantName: string; ownerId: number; ownerName: string; status: JoinStatus }
export interface Inbox { sent: JoinRequest[]; received: JoinRequest[] }
export type Decision = 'accept' | 'reject';
export const statusLabels: Record<JoinStatus, string> = { PENDING: 'Pendiente', ACCEPTED: 'Aceptada', REJECTED: 'Rechazada' };
export interface Publication { subjectId: number; sectionId: number; memberCount: number; capacity: number; proposal: string; availability: string }

const base = '/api/work-groups';
async function post(path: string, conflict: string, body?: Publication) {
  const response = await fetch(base + path, {
    method: 'POST', credentials: 'include',
    headers: { ...csrfHeaders(), ...(body ? { 'Content-Type': 'application/json' } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (response.ok) return;
  const payload = await response.json().catch(() => null) as { message?: string } | null;
  const messages: Record<number, string> = {
    400: 'Revisá los datos del formulario.', 401: 'Tu sesión venció. Volvé a iniciar sesión.',
    403: 'No pudimos autorizar la operación. Revisá tu sesión y tu perfil.',
    404: 'El grupo, la comisión o la solicitud ya no está disponible.', 409: conflict,
  };
  throw new Error(payload?.message || messages[response.status] || 'No pudimos completar la operación. Intentá nuevamente.');
}
export const publishGroup = (draft: Publication) => post('', 'No se pudo publicar el grupo.', draft);
export const completeGroup = (id: number) => post(`/${id}/complete`, 'No pudimos marcar el grupo como completo.');
export const requestToJoin = (id: number) => post(`/${id}/requests`, 'Ya te postulaste o el grupo no tiene vacantes.');
export const resolveRequest = (id: number, decision: Decision) => post(`/requests/${id}/${decision}`, 'La solicitud ya fue resuelta o el grupo está completo.');
