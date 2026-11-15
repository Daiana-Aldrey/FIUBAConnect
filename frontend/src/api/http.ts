import { readCsrfToken } from './csrf';

/**
 * Cliente HTTP compartido para el backend (/api).
 *
 * - Envía siempre la cookie de sesión (`credentials: 'include'`).
 * - Agrega `X-XSRF-TOKEN` automáticamente en POST, PUT, PATCH y DELETE.
 * - Serializa a JSON los cuerpos que no son FormData/Blob/string.
 * - Traduce las respuestas de error a {@link HttpError} con un mensaje legible y,
 *   si el backend lo manda, el detalle de errores de validación por campo.
 */

export interface FieldError {
  field: string;
  message: string;
}

export class HttpError extends Error {
  readonly status: number;
  readonly fieldErrors: FieldError[];

  constructor(status: number, message: string, fieldErrors: FieldError[] = []) {
    super(message);
    this.name = 'HttpError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }

  get isUnauthorized() { return this.status === 401; }
  get isForbidden() { return this.status === 403; }
  get isNotFound() { return this.status === 404; }
}

type Body = unknown;

export interface HttpOptions extends Omit<RequestInit, 'body' | 'method'> {
  /** Mensaje a mostrar si el backend no manda uno propio. */
  fallbackError?: string;
}

const MUTATING = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

const DEFAULT_MESSAGES: Record<number, string> = {
  400: 'Revisá los datos ingresados.',
  401: 'Tu sesión expiró. Volvé a iniciar sesión.',
  403: 'No tenés permiso para realizar esta acción.',
  404: 'El recurso solicitado no existe.',
  413: 'El archivo es demasiado grande.',
  415: 'Tipo de archivo no permitido.',
  429: 'Demasiadas solicitudes. Esperá un momento y volvé a intentar.',
};

function isRawBody(body: Body): body is BodyInit {
  return typeof body === 'string' || body instanceof FormData || body instanceof Blob
    || body instanceof URLSearchParams || body instanceof ArrayBuffer;
}

async function toError(response: Response, fallback?: string): Promise<HttpError> {
  const data = await response.json().catch(() => null) as
    | { message?: string; errors?: FieldError[]; error?: string; detail?: string }
    | null;
  const fieldErrors = Array.isArray(data?.errors) ? data!.errors : [];
  const message = fieldErrors[0]?.message
    || data?.message
    || data?.detail
    || fallback
    || DEFAULT_MESSAGES[response.status]
    || `No se pudo completar la operación (HTTP ${response.status}).`;
  return new HttpError(response.status, message, fieldErrors);
}

async function send<T>(method: string, url: string, body?: Body, options: HttpOptions = {}): Promise<T> {
  const { fallbackError, headers, ...init } = options;
  const finalHeaders = new Headers(headers);
  if (!finalHeaders.has('Accept')) finalHeaders.set('Accept', 'application/json');
  if (MUTATING.has(method)) {
    const token = readCsrfToken();
    if (token) finalHeaders.set('X-XSRF-TOKEN', token);
  }
  let payload: BodyInit | undefined;
  if (body !== undefined) {
    if (isRawBody(body)) {
      payload = body;
    } else {
      payload = JSON.stringify(body);
      if (!finalHeaders.has('Content-Type')) finalHeaders.set('Content-Type', 'application/json');
    }
  }

  const response = await fetch(url, { ...init, method, headers: finalHeaders, body: payload, credentials: 'include' });
  if (!response.ok) throw await toError(response, fallbackError);
  if (response.status === 204) return undefined as T;
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const http = {
  /** Forma genérica, para adaptar helpers existentes. */
  request: send,
  get: <T>(url: string, options?: HttpOptions) => send<T>('GET', url, undefined, options),
  post: <T>(url: string, body?: Body, options?: HttpOptions) => send<T>('POST', url, body, options),
  put: <T>(url: string, body?: Body, options?: HttpOptions) => send<T>('PUT', url, body, options),
  patch: <T>(url: string, body?: Body, options?: HttpOptions) => send<T>('PATCH', url, body, options),
  delete: <T = void>(url: string, options?: HttpOptions) => send<T>('DELETE', url, undefined, options),
};
