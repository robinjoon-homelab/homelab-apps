export type NavigationDocument = {
  readonly id: string;
  readonly spaceId: string;
  readonly spaceSlug: string;
  readonly spaceName: string;
  readonly path: string;
  readonly title: string;
};
export type NavigationPage = { readonly documents: readonly NavigationDocument[]; readonly total: number };
