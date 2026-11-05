/** Spring Security publica este token en la cookie XSRF-TOKEN. */
export function readCsrfToken(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

export function csrfHeaders(): Record<string, string> {
  const token = readCsrfToken();
  return token ? { 'X-XSRF-TOKEN': token } : {};
}
