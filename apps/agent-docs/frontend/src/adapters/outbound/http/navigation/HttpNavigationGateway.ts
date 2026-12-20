import type { NavigationGateway } from '../../../../application/navigation/ports/NavigationGateway';
import type { NavigationPage } from '../../../../domain/navigation/navigation';
import type { HttpClient } from '../shared/httpClient';
import { segment } from '../shared/httpClient';
import { list, num, obj, str } from '../shared/json';

function page(value: unknown): NavigationPage {
  const source = obj(value);
  return {
    total: num(source, 'total'),
    documents: list(source.documents, (value) => {
      const entry = obj(value);
      return {
        id: str(entry, 'id'),
        spaceId: str(entry, 'spaceId'),
        spaceSlug: str(entry, 'spaceSlug'),
        spaceName: str(entry, 'spaceName'),
        path: str(entry, 'path'),
        type: entry.type === 'flow' ? 'flow' : 'doc',
        title: str(entry, 'title'),
      };
    }),
  };
}

export class HttpNavigationGateway implements NavigationGateway {
  constructor(private readonly http: HttpClient) {}
  async isFavorite(id: string): Promise<boolean> {
    return obj(await this.http.get(`/api/navigation/documents/${segment(id)}/favorite`)).enabled === true;
  }
  async recent(): Promise<NavigationPage> {
    return page(await this.http.get('/api/navigation/recent'));
  }
  async favorites(): Promise<NavigationPage> {
    return page(await this.http.get('/api/navigation/favorites'));
  }
  async backlinks(id: string): Promise<NavigationPage> {
    return page(await this.http.get(`/api/navigation/documents/${segment(id)}/backlinks`));
  }
  async recordView(id: string): Promise<void> {
    await this.http.post(`/api/navigation/documents/${segment(id)}/view`);
  }
  async favorite(id: string, enabled: boolean): Promise<void> {
    await this.http.put(`/api/navigation/documents/${segment(id)}/favorite`, { enabled });
  }
}
