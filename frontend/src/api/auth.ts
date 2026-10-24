/** Datos que devuelve GET /api/auth/me cuando hay sesión. */
export interface CurrentUser {
  googleId: string;
  email: string;
  emailVerified: boolean;
  name: string;
  picture?: string;
  onboardingCompleted: boolean;
}

/**
 * URL que inicia el login con Google. La maneja Spring Security en el backend.
 * Va directo al backend (no por el proxy de Vite) para que la URL de retorno sea
 * http://localhost:8080/api/login/oauth2/code/google, la registrada en Google Cloud.
 * La cookie de sesión vale para "localhost" en cualquier puerto, así que después
 * las llamadas a /api desde el frontend la envían igual.
 */
const BACKEND_URL = import.meta.env.VITE_BACKEND_URL ?? 'http://localhost:8080';
export const GOOGLE_LOGIN_URL = `${BACKEND_URL}/api/oauth2/authorization/google`;

/**
 * Devuelve el usuario logueado, o null si no hay sesión (el backend responde 401).
 * Cualquier otro error se propaga.
 */
export async function fetchCurrentUser(signal?: AbortSignal): Promise<CurrentUser | null> {
  const response = await fetch('/api/auth/me', {
    credentials: 'include',
    headers: { Accept: 'application/json' },
    signal,
  });

  if (response.status === 401) {
    return null;
  }
  if (!response.ok) {
    throw new Error(`Error ${response.status} al consultar la sesión`);
  }
  return response.json();
}

/** Mensajes para los códigos de error que manda el backend en ?error=... */
export function loginErrorMessage(code: string | null): string | null {
  switch (code) {
    case null:
      return null;
    case 'invalid_domain':
      return 'Solo pueden ingresar cuentas institucionales @fi.uba.ar. Probá de nuevo con tu correo de la facultad.';
    case 'email_not_verified':
      return 'Tu correo no figura como verificado en Google.';
    default:
      return 'No pudimos validar tu cuenta. Intentá de nuevo.';
  }
}
