import {
  createContext,
  useContext,
  useState,
  useCallback,
  useEffect,
  type ReactNode,
} from 'react';
import { authApi } from '../api/auth.api';
import type { LoginRequest, UserRole } from '../api/types';
import { ApiRequestError } from '../api/client';

interface AuthState {
  isAuthenticated: boolean;
  role: UserRole | null;
  name: string | null;
  isLoading: boolean;
}

interface AuthContextValue extends AuthState {
  login: (credentials: LoginRequest) => Promise<void>;
  logout: () => void;
  /** Lỗi đăng nhập gần nhất */
  loginError: string | null;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>(() => ({
    isAuthenticated: authApi.isAuthenticated(),
    role: authApi.getRole() as UserRole | null,
    name: authApi.getName(),
    isLoading: false,
  }));
  const [loginError, setLoginError] = useState<string | null>(null);

  // Kiểm tra auth khi mount (phòng trường hợp token bị xóa ở tab khác)
  useEffect(() => {
    if (!authApi.isAuthenticated()) {
      setState((s) => ({ ...s, isAuthenticated: false, role: null, name: null }));
    }
  }, []);

  const login = useCallback(async (credentials: LoginRequest) => {
    setState((s) => ({ ...s, isLoading: true }));
    setLoginError(null);

    try {
      const response = await authApi.login(credentials);
      authApi.saveAuth(response);
      setState({
        isAuthenticated: true,
        role: response.role,
        name: response.name,
        isLoading: false,
      });
    } catch (error) {
      setState((s) => ({ ...s, isLoading: false }));
      if (error instanceof ApiRequestError) {
        setLoginError(error.message);
      } else {
        setLoginError('Không thể kết nối đến server');
      }
      throw error;
    }
  }, []);

  const logout = useCallback(() => {
    authApi.logout();
    setState({
      isAuthenticated: false,
      role: null,
      name: null,
      isLoading: false,
    });
    setLoginError(null);
  }, []);

  return (
    <AuthContext.Provider value={{ ...state, login, logout, loginError }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth phải được dùng trong AuthProvider');
  }
  return ctx;
}
