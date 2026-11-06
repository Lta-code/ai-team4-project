/**
 * Quản trị sản phẩm — sẽ hoàn thiện ở Bước 4.
 */
import { useAuth } from '../contexts/AuthContext';
import { useNavigate, Link } from 'react-router-dom';

export default function AdminProductsPage() {
  const { name, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/login', { replace: true });
  };

  return (
    <div className="min-h-screen bg-gray-50">
      <header className="bg-emerald-700 text-white shadow-sm">
        <div className="max-w-7xl mx-auto px-4 py-3 flex items-center justify-between">
          <div className="flex items-center gap-6">
            <h1 className="text-lg font-semibold">Quản trị</h1>
            <nav className="flex gap-4 text-sm">
              <Link to="/admin/products" className="text-white underline">Sản phẩm</Link>
              <Link to="/admin/faqs" className="text-emerald-200 hover:text-white">FAQ</Link>
            </nav>
          </div>
          <div className="flex items-center gap-4">
            <span className="text-sm text-emerald-200">Xin chào, {name}</span>
            <button
              onClick={handleLogout}
              className="text-sm bg-emerald-800 hover:bg-emerald-900 px-3 py-1 rounded"
            >
              Đăng xuất
            </button>
          </div>
        </div>
      </header>
      <main className="max-w-7xl mx-auto px-4 py-8">
        <p className="text-gray-600">Quản trị sản phẩm sẽ được xây dựng ở Bước 4.</p>
      </main>
    </div>
  );
}
