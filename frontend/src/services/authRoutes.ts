import type { AccountRole } from './customerAuthApi';

export const roleRoutes = {
  CUSTOMER: '/client4',
  STAFF: '/staff4',
  ADMIN: '/admin4'
} as const satisfies Record<AccountRole, string>;
