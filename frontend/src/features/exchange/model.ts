export type RequestStatus = 'pending' | 'matched' | 'accepted' | 'rejected' | 'cancelled';
export interface Commission { id: string; schedule: string }
export interface Subject { id: string; name: string; commissions: Commission[] }
export interface NewExchangeRequest { subjectId: string; currentId: string; desiredId: string }
export interface ExchangeRequest extends NewExchangeRequest {
  id: string;
  subjectName: string;
  status: RequestStatus;
  myAcceptance: boolean;
  peerAcceptance: boolean;
  contact?: { userId: number; name: string; email: string };
}
export interface ExchangeData { subjects: Subject[]; requests: ExchangeRequest[] }
export const statusLabels: Record<RequestStatus, string> = {
  pending: 'Pendiente', matched: 'Match encontrado', accepted: 'Aceptada',
  rejected: 'Rechazada', cancelled: 'Cancelada',
};
