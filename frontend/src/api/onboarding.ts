/** Lee el token CSRF que el backend deja en la cookie XSRF-TOKEN. */
function readCsrfToken(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

/** Marca el onboarding del usuario logueado como completado. */
export async function completeOnboarding(): Promise<void> {
  const csrfToken = readCsrfToken();
  const response = await fetch('/api/auth/onboarding/complete', {
    method: 'POST',
    credentials: 'include',
    headers: csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {},
  });

  if (!response.ok) {
    throw new Error(`Error ${response.status} al completar el onboarding`);
  }
}
