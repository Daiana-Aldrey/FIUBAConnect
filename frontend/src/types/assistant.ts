// HU 28 - Asistente académico. Espejo de
// backend/src/main/java/ar/edu/uba/fiuba/connect/assistant/api/AssistantDtos.java
// Endpoint: POST /api/assistant/query  (body AssistantQueryRequest → AssistantQueryResponse)

export type SourceType = 'SUBJECT' | 'MATERIAL' | 'POST' | 'RESOURCE';

export type ResourceKind =
  | 'PROFESSORSHIP'
  | 'ACADEMIC_EVENT'
  | 'WORK_GROUP'
  | 'REVIEW'
  | 'COURSE_EXCHANGE'
  | 'ACADEMIC_STATUS'
  | 'NOTIFICATION'
  | 'CONNECTION'
  | 'CAMPUS_MAP'
  | 'LIBRARY_ITEM';

export type ChatRole = 'USER' | 'ASSISTANT';

export type PlatformActionType =
  | 'UPLOAD_MATERIAL'
  | 'ASK_QUESTION'
  | 'BROWSE_FORUMS'
  | 'FIND_WORK_GROUP'
  | 'VIEW_ACADEMIC_STATUS'
  | 'PLAN_SCHEDULE'
  | 'VIEW_AGENDA'
  | 'COMMISSION_EXCHANGE'
  | 'VIEW_REVIEWS'
  | 'VIEW_CONNECTIONS'
  | 'VIEW_NOTIFICATIONS'
  | 'EDIT_PROFILE'
  | 'VIEW_CAMPUS_MAP'
  | 'VIEW_PROFILE'
  | 'VIEW_LIBRARY'
  | 'VIEW_ACTIVITY'
  | 'VIEW_CHAT';

export interface EligibleSubject {
  code: string;
  name: string;
  forumCode?: string;
}

export interface AcademicContext {
  userId: number | null;
  careerCode?: string;
  careerName?: string;
  planCode?: string;
  materiasCursando: string[];
  materiasAprobadas: string[];
  forumSubjectsCursando: string[];
  materiasHabilitadas?: EligibleSubject[];
  complete: boolean;
  creditosAprobados?: number;
}

export interface AssistantSource {
  id: string;
  type: SourceType;
  resourceKind?: ResourceKind;
  title: string;
  snippet?: string;
  /** Ruta interna real del frontend (react-router), p. ej. /foros/p/42 */
  route: string;
  relevanceScore: number;
  subjectCode?: string;
  subjectName?: string;
  badge?: string;
  boostedByAcademicContext: boolean;
}

export interface PlatformAction {
  label: string;
  description?: string;
  route: string;
  actionType: PlatformActionType;
}

export interface ChatMessage {
  role: ChatRole;
  content: string;
}

export interface AssistantQueryRequest {
  query: string;
  /** Últimos mensajes de la sesión (máx. MAX_HISTORY_MESSAGES). */
  history: ChatMessage[];
}

export interface AssistantQueryResponse {
  /** Markdown simple */
  answer: string;
  hasSufficientContext: boolean;
  sources: AssistantSource[];
  suggestedActions: PlatformAction[];
  appliedAcademicBoost: boolean;
  academicProfileComplete: boolean;
  emptyResultConfirmed?: boolean;
}

export const MAX_HISTORY_MESSAGES = 6;
export const MAX_HISTORY_MESSAGE_LENGTH = 12000;
export const MAX_QUERY_LENGTH = 500;
export const ASSISTANT_CHAT_STORAGE_KEY = 'fiuba-connect.assistant.chat.v1';
