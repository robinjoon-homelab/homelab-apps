import type { ReactNode } from 'react';
import { Outlet } from 'react-router';
import { NotFound } from '../common/States';
import { useServices } from '../../../../config/ServicesContext';
import { HomePage } from '../pages/home/HomePage';
import { useSession } from './SessionContext';

/*
 * Route elements that hand a page its use cases or guard it before it reads anything.
 */

/** S2 home with the personal recent and favorite lists. */
export function HomeRoute() {
  const services = useServices();
  return <HomePage navigation={services.navigation} />;
}

export function RequireOwner({ children }: { children?: ReactNode }) {
  const { me } = useSession();
  return me.owner ? (children ?? <Outlet />) : <NotFound />;
}
