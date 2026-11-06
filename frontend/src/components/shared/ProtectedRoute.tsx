import { Navigate } from 'react-router-dom';
import { useAuth } from '../../contexts/AuthContext';
import type { UserRole } from '../../api/types';
import type { ReactNode } from 'react';

interface Props {
  children: ReactNode;
  requiredRole: UserRole;
}

/**
 * Route bảo vệ — redirect về /login nếu chưa đăng nhập hoặc sai role.
 * Lưu ý: đây chỉ là tiện ích UX, phân quyền thực sự nằm ở backend.
 */
export default function ProtectedRoute({ children, requiredRole }: Props) {
  const { isAuthenticated, role } = useAuth();

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  // ADMIN có quyền truy cập cả staff nếu cần
  if (role !== requiredRole && role !== 'ADMIN') {
    return <Navigate to="/login" replace />;
  }

  return <>{children}</>;
}
