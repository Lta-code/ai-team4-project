/**
 * Trang bán hàng demo — sẽ hoàn thiện ở Bước 4.
 * Hiện tại chỉ là placeholder với chat widget.
 */
import ChatWidget from '../components/chat/ChatWidget';

export default function ShopPage() {
  return (
    <div className="min-h-screen bg-gray-50">
      <header className="bg-white shadow-sm">
        <div className="max-w-7xl mx-auto px-4 py-4">
          <h1 className="text-2xl font-bold text-gray-900">TechShop — Cửa hàng điện tử</h1>
        </div>
      </header>
      <main className="max-w-7xl mx-auto px-4 py-8">
        <p className="text-gray-600">Trang bán hàng sẽ được xây dựng ở Bước 4.</p>
      </main>

      {/* Chat widget — có sẵn trên mọi trang */}
      <ChatWidget />
    </div>
  );
}
