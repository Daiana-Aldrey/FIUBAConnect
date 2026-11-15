import { csrfHeaders } from './csrf';
import {
  MAX_HISTORY_MESSAGES,
  MAX_HISTORY_MESSAGE_LENGTH,
  type AssistantQueryRequest,
  type AssistantQueryResponse,
} from '../types/assistant';

/** Error del asistente con un mensaje listo para mostrarle a la persona. */
export class AssistantApiError extends Error {
  readonly status: number | null;

  constructor(message: string, status: number | null = null) {
    super(message);
    this.name = 'AssistantApiError';
    this.status = status;
  }
}

function friendlyMessage(status: number, detail = ''): string {
  switch (status) {
    case 400: {
      const norm = detail.toLowerCase();
      if (norm.includes('history') || norm.includes('historial') || norm.includes('contenido')) {
        return 'El historial de la conversación superó el tamaño permitido. Intentá iniciar una nueva conversación.';
      }
      return 'No pude procesar tu consulta. Revisá que no esté vacía ni supere los 500 caracteres.';
    }
    case 401:
      return 'Tu sesión expiró. Volvé a iniciar sesión para consultar al asistente.';
    case 403:
      return 'No tenés permiso para usar el asistente en este momento. Probá recargar la página.';
    case 429:
      return 'Hiciste muchas consultas seguidas. Esperá unos segundos y volvé a intentar.';
    default:
      return status >= 500
        ? 'El asistente tuvo un problema de nuestro lado. Probá de nuevo en un momento.'
        : 'No pude completar tu consulta. Probá de nuevo.';
  }
}

/** POST /api/assistant/query */
export async function queryAssistant(
  request: AssistantQueryRequest,
  signal?: AbortSignal,
): Promise<AssistantQueryResponse> {
  const sanitizedHistory = (request.history ?? [])
    .filter((msg) => msg && msg.content && msg.content.trim().length > 0)
    .slice(-MAX_HISTORY_MESSAGES)
    .map((msg) => {
      const trimmed = msg.content.trim();
      return {
        role: msg.role,
        content:
          trimmed.length > MAX_HISTORY_MESSAGE_LENGTH
            ? trimmed.slice(0, MAX_HISTORY_MESSAGE_LENGTH)
            : trimmed,
      };
    });

  const payload: AssistantQueryRequest = {
    query: request.query,
    history: sanitizedHistory,
  };

  let response: Response;
  try {
    response = await fetch('/api/assistant/query', {
      method: 'POST',
      credentials: 'include',
      headers: { ...csrfHeaders(), 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
      signal,
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error;
    throw new AssistantApiError(
      'No pude conectarme con el servidor. Revisá tu conexión e intentá de nuevo.',
    );
  }

  if (!response.ok) {
    let errorDetail = '';
    try {
      errorDetail = await response.text();
    } catch {
      errorDetail = '';
    }
    throw new AssistantApiError(friendlyMessage(response.status, errorDetail), response.status);
  }

  let data: Partial<AssistantQueryResponse>;
  try {
    data = await response.json();
  } catch {
    throw new AssistantApiError('Recibí una respuesta inesperada del asistente. Probá de nuevo.');
  }

  // Normalizamos por si el backend omite alguna colección.
  return {
    answer: data.answer ?? '',
    hasSufficientContext: data.hasSufficientContext ?? true,
    sources: data.sources ?? [],
    suggestedActions: data.suggestedActions ?? [],
    appliedAcademicBoost: data.appliedAcademicBoost ?? false,
    academicProfileComplete: data.academicProfileComplete ?? true,
    emptyResultConfirmed: data.emptyResultConfirmed ?? false,
  };
}
