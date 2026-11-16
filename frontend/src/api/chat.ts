import { readCsrfToken } from './csrf';

export interface OtherUserDTO {
  id: number;
  name: string;
  avatarUrl: string | null;
  careerCode: string | null;
  careerName: string;
}

export interface LastMessageDTO {
  content: string;
  createdAt: string;
  isMine: boolean;
}

export interface ConversationSummaryDTO {
  id: number;
  otherUser: OtherUserDTO;
  lastMessage: LastMessageDTO | null;
  unreadCount: number;
  connectionStatus: 'ACTIVE' | 'INACTIVE';
  canReply: boolean;
}

export interface MessageDTO {
  id: number;
  conversationId: number;
  senderId: number;
  senderName: string;
  content: string;
  createdAt: string;
  readAt: string | null;
  isMine: boolean;
  deliveryStatus: 'SENT' | 'DELIVERED' | 'READ';
}

export interface MessagesPageDTO {
  messages: MessageDTO[];
  hasMore: boolean;
  oldestMessageId: number | null;
  connectionStatus: 'ACTIVE' | 'INACTIVE';
  canReply: boolean;
}

async function apiFetch<T>(url: string, options: RequestInit = {}): Promise<T> {
  const token = readCsrfToken();
  const response = await fetch(url, {
    ...options,
    credentials: 'include',
    headers: {
      'Accept': 'application/json',
      ...(token ? { 'X-XSRF-TOKEN': token } : {}),
      ...(options.body ? { 'Content-Type': 'application/json' } : {}),
      ...options.headers,
    },
  });

  if (!response.ok) {
    const err = await response.json().catch(() => ({ message: 'Error de servidor' }));
    const error = new Error(err.message || `Error ${response.status}`);
    (error as any).status = response.status;
    throw error;
  }
  return response.json() as Promise<T>;
}

export const chatApi = {
  getConversations: () =>
    apiFetch<ConversationSummaryDTO[]>('/api/conversations'),

  getConversation: (id: number) =>
    apiFetch<ConversationSummaryDTO>(`/api/conversations/${id}`),

  /** Devuelve la conversación 1 a 1 con el usuario, creándola si no existe (requiere conexión activa). */
  getOrCreateConversation: (targetUserId: number) =>
    apiFetch<ConversationSummaryDTO>('/api/conversations', {
      method: 'POST',
      body: JSON.stringify({ targetUserId }),
    }),

  getMessages: (conversationId: number, beforeId?: number | null, limit = 30) => {
    const params = new URLSearchParams({ limit: String(limit) });
    if (beforeId) params.append('beforeId', String(beforeId));
    return apiFetch<MessagesPageDTO>(`/api/conversations/${conversationId}/messages?${params.toString()}`);
  },

  sendMessage: (conversationId: number, content: string) =>
    apiFetch<MessageDTO>(`/api/conversations/${conversationId}/messages`, {
      method: 'POST',
      body: JSON.stringify({ content }),
    }),

  markAsRead: (conversationId: number) =>
    apiFetch<{ updatedCount: number }>(`/api/conversations/${conversationId}/read`, {
      method: 'PUT',
    }),
};
