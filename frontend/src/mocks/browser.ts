import { setupWorker } from 'msw/browser';
import { guestHandlers } from './handlers/guest.handlers';
import { staffHandlers } from './handlers/staff.handlers';
import { adminHandlers } from './handlers/admin.handlers';
import { authHandlers } from './handlers/auth.handlers';

export const worker = setupWorker(
  ...guestHandlers,
  ...staffHandlers,
  ...adminHandlers,
  ...authHandlers,
);
