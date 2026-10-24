import type { ExchangeData, NewExchangeRequest } from './model';

export interface ExchangeGateway {
  cancel(id: string): Promise<ExchangeData>;
  respond(id: string, decision: 'accept' | 'reject'): Promise<ExchangeData>;
  load(): Promise<ExchangeData>;
  publish(request: NewExchangeRequest): Promise<ExchangeData>;
}
