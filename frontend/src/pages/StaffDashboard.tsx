/**
 * Giao diện nhân viên hỗ trợ — sẽ hoàn thiện ở Bước 3.
 */
import { useAuth } from '../contexts/AuthContext';
import { useNavigate } from 'react-router-dom';

export default function StaffDashboard() {
  const { name, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/login', { replace: true });
  };

  return (
    <div className="min-h-screen bg-gray-50">
      <header className="bg-blue-700 text-white shadow-sm">
        <div className="max-w-7xl mx-auto px-4 py-3 flex items-center justify-between">
          <h1 className="text-lg font-semibold">Hỗ trợ khách hàng</h1>
          <div className="flex items-center gap-4">
            <span className="text-sm text-blue-200">Xin chào, {name}</span>
            <button
              onClick={handleLogout}
              className="text-sm bg-blue-800 hover:bg-blue-900 px-3 py-1 rounded"
            >
              Đăng xuất
            </button>
          </div>
        </div>
      </header>
      <main className="max-w-7xl mx-auto px-4 py-8">
        <p className="text-gray-600">Giao diện nhân viên sẽ được xây dựng ở Bước 3.</p>
      </main>
    </div>
  );
}
