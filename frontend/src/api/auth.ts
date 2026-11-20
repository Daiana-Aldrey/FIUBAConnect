import { readCsrfToken } from './csrf';
import { invalidatePersonalProfileCache } from './profile';
import { ASSISTANT_CHAT_STORAGE_KEY } from '../types/assistant';
/** Datos que devuelve GET /api/auth/me cuando hay sesión. */
export interface CurrentUser {
  googleId: string;
  email: string;
  emailVerified: boolean;
  name: string;
  givenName?: string | null;
  familyName?: string | null;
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
const GOOGLE_LOGIN_URL = `${BACKEND_URL}/api/oauth2/authorization/google`;

/** Marca que el usuario cerró sesión: el próximo login pide elegir la cuenta de Google. */
const SELECT_ACCOUNT_KEY = 'fiuba-connect-select-account';

let cachedCurrentUser: CurrentUser | null = null;

/** Último usuario autenticado obtenido por fetchCurrentUser en esta sesión de SPA. */
export function getCachedCurrentUser(): CurrentUser | null {
  return cachedCurrentUser;
}

/**
 * Limpia el estado persistido del planificador y la agenda en localStorage.
 */
export function clearSchedulerLocalStorage(): void {
  try {
    localStorage.removeItem('fiuba_scheduler_last_user');
    localStorage.removeItem('fiuba_scheduler_state');
    localStorage.removeItem('official_plan_agenda_ids');
    localStorage.removeItem('agenda_events');
    localStorage.removeItem('official_plan_name');

    const keysToRemove: string[] = [];
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i);
      if (key && key.startsWith('fiuba_scheduler_state_')) {
        keysToRemove.push(key);
      }
    }
    keysToRemove.forEach((key) => localStorage.removeItem(key));
  } catch {
    // Ignorar errores si localStorage no está disponible
  }
}

/**
 * Limpia todos los datos locales asociados a la cuenta/sesión previa en localStorage
 * (avatar, estado del planificador y eventos cacheados de la agenda).
 */
export function clearUserLocalStorage(): void {
  cachedCurrentUser = null;
  invalidatePersonalProfileCache();
  try {
    localStorage.removeItem('user_avatar');
    localStorage.removeItem('user_avatar_type');
    sessionStorage.removeItem(ASSISTANT_CHAT_STORAGE_KEY);
  } catch {
    // Ignorar errores si localStorage no está disponible
  }
  clearSchedulerLocalStorage();
}

/**
 * URL del botón de login. Normalmente Google entra directo con la cuenta ya abierta;
 * después de cerrar sesión se pide elegir la cuenta, para que pueda entrar otra persona.
 */
export function googleLoginUrl(): string {
  let selectAccount = false;
  try {
    selectAccount = localStorage.getItem(SELECT_ACCOUNT_KEY) !== null;
  } catch {
    // Sin acceso a localStorage se usa el login normal
  }
  return selectAccount ? `${GOOGLE_LOGIN_URL}?select_account` : GOOGLE_LOGIN_URL;
}

/**
 * Devuelve el usuario logueado, o null si no hay sesión (el backend responde 401).
 * Cualquier otro error se propaga.
 */
export async function fetchCurrentUser(signal?: AbortSignal): Promise<CurrentUser | null> {
  const response = await fetch('/api/auth/me', {
    credentials: 'include',
    cache: 'no-store',
    headers: { Accept: 'application/json' },
    signal,
  });

  if (response.status === 401) {
    clearUserLocalStorage();
    return null;
  }
  if (!response.ok) {
    throw new Error(`Error ${response.status} al consultar la sesión`);
  }
  // Ya entró alguien: el próximo login vuelve a ser directo
  localStorage.removeItem(SELECT_ACCOUNT_KEY);
  const user: CurrentUser = await response.json();
  cachedCurrentUser = user;
  if (!user.onboardingCompleted) {
    clearSchedulerLocalStorage();
  }
  return user;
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

/**
 * Cierra la sesión en el backend y borra los datos locales del usuario,
 * para que otra persona pueda entrar desde la misma computadora.
 */
export async function logout(): Promise<void> {
  const csrfToken = readCsrfToken();

  const response = await fetch('/api/logout', {
    method: 'POST',
    credentials: 'include',
    headers: csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {},
  });
  if (!response.ok) {
    throw new Error(`Error ${response.status} al cerrar la sesión`);
  }

  clearUserLocalStorage();
  sessionStorage.removeItem('fiuba-connect-return-to');
  localStorage.setItem(SELECT_ACCOUNT_KEY, '1');
}
