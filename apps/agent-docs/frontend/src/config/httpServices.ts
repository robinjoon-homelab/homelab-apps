import { HttpMembershipGateway } from '../adapters/outbound/http/membership/HttpMembershipGateway';
import { HttpActivityGateway } from '../adapters/outbound/http/activity/HttpActivityGateway';
import { HttpAssetGateway } from '../adapters/outbound/http/asset/HttpAssetGateway';
import {
  HttpConnectionGateway,
  HttpOAuthRequestGateway,
} from '../adapters/outbound/http/connection/HttpConnectionGateway';
import { HttpDocumentEventsGateway } from '../adapters/outbound/http/document/HttpDocumentEventsGateway';
import { HttpDocumentGateway } from '../adapters/outbound/http/document/HttpDocumentGateway';
import { HttpInboxGateway } from '../adapters/outbound/http/inbox/HttpInboxGateway';
import { HttpNavigationGateway } from '../adapters/outbound/http/navigation/HttpNavigationGateway';
import { HttpSearchGateway } from '../adapters/outbound/http/search/HttpSearchGateway';
import { HttpSessionGateway } from '../adapters/outbound/http/session/HttpSessionGateway';
import type { FetchLike } from '../adapters/outbound/http/shared/httpClient';
import { HttpClient } from '../adapters/outbound/http/shared/httpClient';
import { HttpSpaceGateway } from '../adapters/outbound/http/space/HttpSpaceGateway';
import { HttpThreadGateway } from '../adapters/outbound/http/thread/HttpThreadGateway';
import type { Services } from './services';
import { assembleServices, systemClock } from './services';

export function createHttpServices(): Services {
  const fetch: FetchLike = (input, init) => window.fetch(input, init);
  const http = new HttpClient({ fetch, cookies: () => document.cookie });
  return assembleServices(
    {
      memberships: new HttpMembershipGateway(http),
      session: new HttpSessionGateway(http),
      spaces: new HttpSpaceGateway(http),
      documents: new HttpDocumentGateway(http),
      // The session cookie authenticates the stream; EventSource reconnects on its own.
      documentEvents: new HttpDocumentEventsGateway((url) => new EventSource(url, { withCredentials: true })),
      threads: new HttpThreadGateway(http),
      assets: new HttpAssetGateway(http),
      search: new HttpSearchGateway(http),
      inbox: new HttpInboxGateway(http),
      activity: new HttpActivityGateway(http),
      connections: new HttpConnectionGateway(http),
      oauthRequests: new HttpOAuthRequestGateway(http),
      navigation: new HttpNavigationGateway(http),
    },
    systemClock,
    false,
  );
}
