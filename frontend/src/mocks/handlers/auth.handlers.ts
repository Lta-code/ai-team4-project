import { http, HttpResponse, delay } from 'msw';
import { v4 as uuidv4 } from 'uuid';
import type { LoginRequest, LoginResponse } from '../../api/types';

// Mock accounts
const mockAccounts = [
  { email: 'staff@demo.com', password: '123456', role: 'STAFF' as const, name: 'Nhân viên Demo' },
  { email: 'admin@demo.com', password: '123456', role: 'ADMIN' as const, name: 'Quản trị viên Demo' },
];

export const authHandlers = [
  // POST /api/v1/auth/login
  http.post('/api/v1/auth/login', async ({ request }) => {
    await delay(500);

    const body = (await request.json()) as LoginRequest;
    const account = mockAccounts.find(
      (a) => a.email === body.email && a.password === body.password,
    );

    if (!account) {
      return HttpResponse.json(
        {
          code: 'VALIDATION_ERROR',
          message: 'Email hoặc mật khẩu không đúng',
          requestId: uuidv4(),
        },
        { status: 400 },
      );
    }

    const response: LoginResponse = {
      token: `mock-jwt-${account.role.toLowerCase()}-${uuidv4()}`,
      role: account.role,
      name: account.name,
    };

    return HttpResponse.json(response);
  }),
];
