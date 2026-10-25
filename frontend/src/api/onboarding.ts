import type { OnboardingPreferences } from '../data/onboardingOptions';
import { clearSchedulerLocalStorage } from './auth';

/** Lee el token CSRF que el backend deja en la cookie XSRF-TOKEN. */
function readCsrfToken(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

/** Guarda intereses y preferencias del usuario logueado y completa el onboarding. */
export async function completeOnboarding(preferences: OnboardingPreferences): Promise<void> {
  const csrfToken = readCsrfToken();
  const response = await fetch('/api/users/me/onboarding', {
    method: 'POST',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {}),
    },
    body: JSON.stringify(preferences),
  });

  if (!response.ok) {
    throw new Error(`Error ${response.status} al completar el onboarding`);
  }

  clearSchedulerLocalStorage();
}
