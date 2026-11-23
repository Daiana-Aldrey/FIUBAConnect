import { http } from './http';

export interface ConnectionRequestDTO {
  id: number;
  fromUserId: number;
  fromUserName: string;
  toUserId: number;
  toUserName: string;
  fromUserAvatarUrl: string | null;
  toUserAvatarUrl: string | null;
  status: 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED';
  createdAt: string;
  resolvedAt: string | null;
}

export interface ConnectionStatusDTO {
  status: 'NONE' | 'PENDING_SENT' | 'PENDING_RECEIVED' | 'CONNECTED' | 'BLOCKED' | 'COOLDOWN' | 'SELF';
  requestId: number | null;
  requestStatus: string | null;
  requestCreatedAt: string | null;
}

export interface UserConnectionDTO {
  id: number;
  userId: number;
  userName: string;
  avatarUrl: string | null;
  createdAt: string;
}

export interface SuggestedMatchDTO {
  avatarUrl?: string | null;
  userId: number;
  name: string;
  reason: string;
  commonSubjects: number;
  commonInterests?: number;
  sharedInterests?: string[];
  sameCampus?: boolean;
  sameShift?: boolean;
  campus?: string | null;
  shift?: string | null;
  matchScore?: number;
  /** Las sugerencias ya excluyen conectados, bloqueados y pendientes. */
  connectionStatus?: 'NONE' | 'COOLDOWN';
}

export interface PublicProfileDTO {
  userId: number;
  name: string;
  careerCode: string | null;
  campus: string | null;
  shift: string | null;
  avatarUrl: string | null;
  padron: string | null;
  institutionalEmail: string | null;
  subjects: { code: string; name: string; state: string; common: boolean }[];
  interests: string[];
}

export interface UserSearchResultDTO {
  userId: number;
  name: string;
  careerCode: string | null;
  careerName: string | null;
  campus: string | null;
  shift: string | null;
  avatarUrl: string | null;
  connectionStatus: Exclude<ConnectionStatusDTO['status'], 'SELF'>;
  requestId: number | null;
  /** Motivo de afinidad; solo viene cuando mode es SUGGESTED. */
  matchReason: string | null;
}

export interface UserSearchPageDTO {
  results: UserSearchResultDTO[];
  page: number;
  pageSize: number;
  total: number;
  totalPages: number;
  /** SEARCH: coincidencias por nombre. SUGGESTED: no hubo coincidencias y se sugieren perfiles por afinidad. */
  mode: 'SEARCH' | 'SUGGESTED';
}

export interface UserSearchParams {
  career?: string;
  /** Página (empieza en 0), de 10 perfiles cada una. */
  page?: number;
  signal?: AbortSignal;
}

function apiFetch<T>(url: string, options: RequestInit = {}): Promise<T> {
  const { method = 'GET', body, headers, ...rest } = options;
  const jsonHeaders: Record<string, string> = typeof body === 'string' ? { 'Content-Type': 'application/json' } : {};
  return http.request<T>(method.toUpperCase(), url, body ?? undefined, {
    ...rest,
    headers: { ...jsonHeaders, ...(headers as Record<string, string> | undefined) },
  });
}

export const connectionsApi = {
  createRequest: (targetUserId: number) =>
    apiFetch<ConnectionRequestDTO>('/api/connections/requests', {
      method: 'POST',
      body: JSON.stringify({ targetUserId }),
    }),

  getSentRequests: () =>
    apiFetch<ConnectionRequestDTO[]>('/api/connections/requests/sent'),

  getReceivedRequests: () =>
    apiFetch<ConnectionRequestDTO[]>('/api/connections/requests/received'),

  getPendingReceivedRequests: () =>
    apiFetch<ConnectionRequestDTO[]>('/api/connections/requests/pending'),

  acceptRequest: (requestId: number) =>
    apiFetch<ConnectionRequestDTO>(`/api/connections/requests/${requestId}/accept`, { method: 'PUT' }),

  rejectRequest: (requestId: number) =>
    apiFetch<ConnectionRequestDTO>(`/api/connections/requests/${requestId}/reject`, { method: 'PUT' }),

  cancelRequest: (requestId: number) =>
    apiFetch<ConnectionRequestDTO>(`/api/connections/requests/${requestId}`, { method: 'DELETE' }),

  getConnections: () =>
    apiFetch<UserConnectionDTO[]>('/api/connections/connections'),

  /** Deja de estar conectado con el usuario (lo puede hacer cualquiera de los dos). */
  disconnect: (otherUserId: number) =>
    apiFetch<void>(`/api/connections/connections/${otherUserId}`, { method: 'DELETE' }),

  getConnectionStatus: (otherUserId: number) =>
    apiFetch<ConnectionStatusDTO>(`/api/connections/status/${otherUserId}`),

  getSuggestedMatches: (limit = 20) =>
    apiFetch<SuggestedMatchDTO[]>(`/api/connections/suggested?limit=${limit}`),

  searchUsers: (query: string, { career, page = 0, signal }: UserSearchParams = {}) => {
    const params = new URLSearchParams({ q: query, page: String(page) });
    if (career) params.set('career', career);
    return apiFetch<UserSearchPageDTO>(`/api/connections/search?${params.toString()}`, { signal });
  },

  getPublicProfile: (userId: number) =>
    apiFetch<PublicProfileDTO>(`/api/connections/profile/${userId}`),
};