import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider } from './contexts/AuthContext';

// Pages — sẽ được tạo ở các bước sau, tạm dùng placeholder
import ShopPage from './pages/ShopPage';
import LoginPage from './pages/LoginPage';
import StaffDashboard from './pages/StaffDashboard';
import AdminProductsPage from './pages/AdminProductsPage';
import AdminFaqsPage from './pages/AdminFaqsPage';
import ProtectedRoute from './components/shared/ProtectedRoute';

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          {/* Trang bán hàng — khách truy cập, có chat widget */}
          <Route path="/" element={<ShopPage />} />

          {/* Đăng nhập staff / admin */}
          <Route path="/login" element={<LoginPage />} />

          {/* Nhân viên hỗ trợ */}
          <Route
            path="/staff/*"
            element={
              <ProtectedRoute requiredRole="STAFF">
                <StaffDashboard />
              </ProtectedRoute>
            }
          />

          {/* Quản trị */}
          <Route
            path="/admin/products"
            element={
              <ProtectedRoute requiredRole="ADMIN">
                <AdminProductsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/faqs"
            element={
              <ProtectedRoute requiredRole="ADMIN">
                <AdminFaqsPage />
              </ProtectedRoute>
            }
          />
          <Route path="/admin" element={<Navigate to="/admin/products" replace />} />

          {/* Fallback */}
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  );
}
