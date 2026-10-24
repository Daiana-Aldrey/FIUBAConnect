import type { ExchangeData, NewExchangeRequest } from './model';

export interface ExchangeGateway {
  load(): Promise<ExchangeData>;
  publish(request: NewExchangeRequest): Promise<ExchangeData>;
}
