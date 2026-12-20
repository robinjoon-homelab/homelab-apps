export type NavigationDocument = {
  readonly type?: 'doc' | 'flow';
  readonly id: string;
  readonly spaceId: string;
  readonly spaceSlug: string;
  readonly spaceName: string;
  readonly path: string;
  readonly title: string;
};
export type NavigationPage = { readonly documents: readonly NavigationDocument[]; readonly total: number };
