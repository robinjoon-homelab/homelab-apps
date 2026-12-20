import type { NavigationGateway } from './ports/NavigationGateway';

export type NavigationUseCases = NavigationGateway;
export function createNavigationUseCases(gateway: NavigationGateway): NavigationUseCases {
  return {
    isFavorite: (id) => gateway.isFavorite(id),
    recent: () => gateway.recent(),
    favorites: () => gateway.favorites(),
    backlinks: (id) => gateway.backlinks(id),
    recordView: (id) => gateway.recordView(id),
    favorite: (id, enabled) => gateway.favorite(id, enabled),
  };
}
