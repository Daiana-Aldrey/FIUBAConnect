import { useCallback, useEffect, useRef, useState } from 'react';
import { AssistantApiError, queryAssistant } from '../../api/assistant';
import {
  ASSISTANT_CHAT_STORAGE_KEY,
  MAX_HISTORY_MESSAGES,
  MAX_QUERY_LENGTH,
  type AssistantQueryResponse,
  type ChatMessage,
} from '../../types/assistant';

export interface UserChatMessage {
  id: string;
  role: 'USER';
  content: string;
}

export interface AssistantChatMessage {
  id: string;
  role: 'ASSISTANT';
  content: string;
  response?: AssistantQueryResponse;
  /** Mensaje de error de red/servidor (no es una respuesta del asistente). */
  error?: boolean;
}

export type ChatEntry = UserChatMessage | AssistantChatMessage;

function loadStored(): ChatEntry[] {
  try {
    const raw = sessionStorage.getItem(ASSISTANT_CHAT_STORAGE_KEY);
    const parsed: unknown = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? (parsed as ChatEntry[]) : [];
  } catch {
    return [];
  }
}

let counter = 0;
const newId = () => `m${Date.now().toString(36)}${(counter++).toString(36)}`;

/** Estado del chat: mensajes de la sesión (sessionStorage) y envío con los últimos 6 como historial. */
export function useAssistantChat() {
  const [messages, setMessages] = useState<ChatEntry[]>(loadStored);
  const [pending, setPending] = useState(false);
  const abortRef = useRef<AbortController | null>(null);
  const messagesRef = useRef(messages);
  messagesRef.current = messages;

  useEffect(() => {
    try {
      if (messages.length === 0) {
        sessionStorage.removeItem(ASSISTANT_CHAT_STORAGE_KEY);
      } else {
        sessionStorage.setItem(ASSISTANT_CHAT_STORAGE_KEY, JSON.stringify(messages));
      }
    } catch {
      /* sessionStorage lleno o bloqueado: el chat sigue funcionando en memoria */
    }
  }, [messages]);

  useEffect(() => () => abortRef.current?.abort(), []);

  const run = useCallback(async (query: string, base: ChatEntry[]) => {
    const history: ChatMessage[] = base
      .filter((m) => !(m.role === 'ASSISTANT' && m.error))
      .slice(-MAX_HISTORY_MESSAGES)
      .map((m) => ({ role: m.role, content: m.content }));

    const controller = new AbortController();
    abortRef.current = controller;
    setPending(true);
    try {
      const response = await queryAssistant({ query, history }, controller.signal);
      setMessages((prev) => [
        ...prev,
        { id: newId(), role: 'ASSISTANT', content: response.answer, response },
      ]);
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') return;
      const message = error instanceof AssistantApiError
        ? error.message
        : 'Algo salió mal al consultar al asistente. Probá de nuevo.';
      setMessages((prev) => [...prev, { id: newId(), role: 'ASSISTANT', content: message, error: true }]);
    } finally {
      if (abortRef.current === controller) abortRef.current = null;
      setPending(false);
    }
  }, []);

  const send = useCallback((text: string) => {
    const query = text.trim().slice(0, MAX_QUERY_LENGTH);
    if (!query || abortRef.current) return false;
    const base = messagesRef.current;
    const userMessage: UserChatMessage = { id: newId(), role: 'USER', content: query };
    setMessages([...base, userMessage]);
    void run(query, base);
    return true;
  }, [run]);

  /** Reintenta la última consulta después de un error. */
  const retry = useCallback(() => {
    if (abortRef.current) return;
    const current = messagesRef.current;
    const last = current[current.length - 1];
    if (!last || last.role !== 'ASSISTANT' || !last.error) return;
    const withoutError = current.slice(0, -1);
    const lastUser = withoutError[withoutError.length - 1];
    if (!lastUser || lastUser.role !== 'USER') return;
    setMessages(withoutError);
    void run(lastUser.content, withoutError.slice(0, -1));
  }, [run]);

  const clear = useCallback(() => {
    abortRef.current?.abort();
    abortRef.current = null;
    setPending(false);
    setMessages([]);
    try {
      sessionStorage.removeItem(ASSISTANT_CHAT_STORAGE_KEY);
      localStorage.removeItem(ASSISTANT_CHAT_STORAGE_KEY);
    } catch {
      /* ignorar si el almacenamiento está bloqueado */
    }
  }, []);

  return { messages, pending, send, retry, clear };
}
