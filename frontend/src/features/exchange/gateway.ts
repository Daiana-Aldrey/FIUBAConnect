import { http } from '../../api/http';
import type { ExchangeData, NewExchangeRequest } from './model';

export interface ExchangeGateway {
  cancel(id: string): Promise<ExchangeData>;
  respond(id: string, decision: 'accept' | 'reject'): Promise<ExchangeData>;
  load(): Promise<ExchangeData>;
  publish(request: NewExchangeRequest): Promise<ExchangeData>;
}

export const exchangeGateway: ExchangeGateway = {
  load: () =>
    http.get<ExchangeData>('/api/exchange', {
      fallbackError: 'No pudimos cargar tus solicitudes. Intentá de nuevo.',
    }),
  publish: (request: NewExchangeRequest) =>
    http.post<ExchangeData>('/api/exchange/requests', request, {
      fallbackError: 'No pudimos guardar el cambio. Intentá de nuevo.',
    }),
  cancel: (id: string) =>
    http.post<ExchangeData>(`/api/exchange/requests/${encodeURIComponent(id)}/cancel`, undefined, {
      fallbackError: 'No pudimos cancelar la solicitud. Intentá de nuevo.',
    }),
  respond: (id: string, decision: 'accept' | 'reject') =>
    http.post<ExchangeData>(`/api/exchange/requests/${encodeURIComponent(id)}/respond`, { decision }, {
      fallbackError: 'No pudimos guardar tu respuesta. Intentá de nuevo.',
    }),
};
