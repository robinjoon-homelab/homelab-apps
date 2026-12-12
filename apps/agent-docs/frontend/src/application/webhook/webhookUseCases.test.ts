import { describe, expect, it } from 'vitest';
import type {
  IssuedWebhook,
  WebhookDelivery,
  WebhookDraft,
  WebhookEndpoint,
} from '../../domain/webhook/webhook';
import type { WebhookGateway } from './ports/WebhookGateway';
import { createWebhookUseCases } from './webhookUseCases';

function endpoint(id: string, createdAt: string, active: boolean): WebhookEndpoint {
  return {
    id,
    url: 'https://hooks.example.com',
    events: ['comment.created'],
    active,
    createdAt,
    secretRotatedAt: null,
    stoppedAt: active ? null : createdAt,
    stopReason: active ? null : 'owner',
  };
}

class FakeWebhookGateway implements WebhookGateway {
  readonly endpoints: WebhookEndpoint[];

  constructor(endpoints: WebhookEndpoint[]) {
    this.endpoints = endpoints;
  }

  list(): Promise<WebhookEndpoint[]> {
    return Promise.resolve(this.endpoints);
  }

  register(draft: WebhookDraft): Promise<IssuedWebhook> {
    const registered = { ...endpoint('new', '2026-11-16T04:00:00Z', true), ...draft };
    this.endpoints.push(registered);
    return Promise.resolve({ endpoint: registered, secret: 'whsec_x' });
  }

  stop(endpointId: string): Promise<WebhookEndpoint> {
    return Promise.resolve(endpoint(endpointId, '2026-11-16T03:00:00Z', false));
  }

  rotateSecret(endpointId: string): Promise<IssuedWebhook> {
    return Promise.resolve({
      endpoint: endpoint(endpointId, '2026-11-16T03:00:00Z', true),
      secret: 'whsec_y',
    });
  }

  deliveries(_endpointId: string, limit: number): Promise<WebhookDelivery[]> {
    return Promise.resolve(Array.from({ length: Math.min(limit, 60) }, () => ({}) as WebhookDelivery));
  }
}

describe('webhook use cases', () => {
  it('lists active endpoints first, each group newest first', async () => {
    const gateway = new FakeWebhookGateway([
      endpoint('old', '2026-11-01T00:00:00Z', true),
      endpoint('stopped', '2026-11-10T00:00:00Z', false),
      endpoint('new', '2026-11-05T00:00:00Z', true),
    ]);
    const ids = (await createWebhookUseCases(gateway).list()).map((e) => e.id);
    expect(ids).toEqual(['new', 'old', 'stopped']);
  });

  it('lists only the normalized endpoint and rejects a draft with credentials and no events', async () => {
    const gateway = new FakeWebhookGateway([]);
    const useCases = createWebhookUseCases(gateway);
    const refused = await useCases.register({ url: 'https://u:p@h.example', events: [] });
    expect(refused).toEqual({ ok: false, error: ['url_credentials', 'no_events'] });
    expect(await useCases.list()).toEqual([]);
    const issued = await useCases.register({
      url: ' https://h.example ',
      events: ['comment.mentioned', 'comment.created'],
    });
    expect(issued.ok && issued.value.secret).toBe('whsec_x');
    expect(await useCases.list()).toMatchObject([
      { active: true, url: 'https://h.example', events: ['comment.created', 'comment.mentioned'] },
    ]);
  });

  it('reads one page of recent deliveries', async () => {
    const deliveries = await createWebhookUseCases(new FakeWebhookGateway([])).deliveries('wh1');
    expect(deliveries).toHaveLength(50);
  });
});
