import type { ExchangeData, NewExchangeRequest } from './model';

export interface ExchangeGateway {
  cancel(id: string): Promise<ExchangeData>;
  respond(id: string, decision: 'accept' | 'reject'): Promise<ExchangeData>;
  load(): Promise<ExchangeData>;
  publish(request: NewExchangeRequest): Promise<ExchangeData>;
}

/** Spring Security expone el token CSRF en la cookie XSRF-TOKEN. */
function csrfHeaders(): Record<string, string> {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? { 'X-XSRF-TOKEN': decodeURIComponent(match[1]) } : {};
}

async function send(url: string, method = 'GET', body?: unknown): Promise<ExchangeData> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...csrfHeaders(),
  };
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }

  const response = await fetch(url, {
    method,
    credentials: 'include',
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  if (!response.ok) {
    throw new Error(`Error ${response.status} en el cambio de comisión`);
  }
  return response.json() as Promise<ExchangeData>;
}

export const exchangeGateway: ExchangeGateway = {
  load: () => send('/api/exchange'),
  publish: (request: NewExchangeRequest) => send('/api/exchange/requests', 'POST', request),
  cancel: (id: string) =>
    send(`/api/exchange/requests/${encodeURIComponent(id)}/cancel`, 'POST'),
  respond: (id: string, decision: 'accept' | 'reject') =>
    send(`/api/exchange/requests/${encodeURIComponent(id)}/respond`, 'POST', { decision }),
};
