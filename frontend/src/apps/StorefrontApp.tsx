import { useEffect, useRef, useState } from 'react';
import {
  Headset,
  MessageCircle,
  PackageSearch,
  RefreshCw,
  ShieldCheck,
  ShoppingBag,
  ShoppingCart,
  Sparkles,
  Truck
} from 'lucide-react';
import type {
  ApiErrorResponse,
  CartItem,
  CatalogProductDto,
  ProductVariantDto,
  MockNetworkFaultConfig
} from '../types/contracts';
import {
  getFaultConfig,
  publishWidgetQaTelemetry,
  subscribeCrossTabStateSync,
  subscribeQaActions
} from '../services/mockBackendService';
import { useCart } from '../hooks/useCart';
import {
  ChatWidget,
  type PendingChatPrompt,
  type QaWidgetAction
} from '../components/ChatWidget';
import { ProductCatalog } from '../components/storefront/ProductCatalog';
import { ProductDetailModal } from '../components/storefront/ProductDetailModal';
import { CartCheckoutDrawer } from '../components/storefront/CartCheckoutDrawer';
import { OrderTrackerModal } from '../components/storefront/OrderTrackerModal';
import { CustomerAccountMenu, useCustomerAuth } from '../customer/CustomerAuth';
import { productAiPrompt } from '../services/productAiPrompt';

export function StorefrontApp() {
  const customerAuth = useCustomerAuth();
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);
  const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
  const [hasLastAttempt, setHasLastAttempt] = useState<boolean>(false);
  const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);
  const [chatOpenTrigger, setChatOpenTrigger] = useState<number>(0);

  const [selectedProduct, setSelectedProduct] = useState<CatalogProductDto | null>(null);
  const [isCartOpen, setIsCartOpen] = useState<boolean>(false);
  const [isOrdersOpen, setIsOrdersOpen] = useState<boolean>(false);

  const cart = useCart();
  const promptCounterRef = useRef<number>(0);

  useEffect(() => {
    const unsubState = subscribeCrossTabStateSync(() => {
      setFaultConfig(getFaultConfig());
      setSyncRevision((prev) => prev + 1);
    });
    const unsubQa = subscribeQaActions((action) => {
      setQaAction(action);
    });
    return () => {
      unsubState();
      unsubQa();
    };
  }, []);

  useEffect(() => {
    publishWidgetQaTelemetry({ hasLastAttempt, lastWidgetError });
  }, [hasLastAttempt, lastWidgetError]);

  const enqueuePrompt = (text: string): void => {
    promptCounterRef.current += 1;
    setPendingPrompt({
      id: promptCounterRef.current,
      text
    });
  };

  const handleAskProduct = (product: CatalogProductDto, variant?: ProductVariantDto): void => {
    enqueuePrompt(productAiPrompt(product, variant));
  };

  const handleOpenChat = (): void => {
    setChatOpenTrigger((prev) => prev + 1);
  };

  const handleBuyNow = (item: CartItem): void => {
    cart.addItem(item);
    setIsCartOpen(true);
  };

  return (
    <div className="app-shell">
      <header className="editorial-topbar">
        <div className="editorial-topbar-inner">
          <a href="#collection" className="brand-mark">
            <span className="brand-icon-box" aria-hidden="true">
              <ShoppingBag size={15} />
            </span>
            <span>ATELIER 4</span>
          </a>

          <nav aria-label="Điều hướng chính" className="topbar-nav-links">
            <a href="#collection" className="topbar-nav-link">
              Bộ sưu tập
            </a>
            <a href="#catalog" className="topbar-nav-link">
              Sản phẩm
            </a>
            <a href="#policy-faq" className="topbar-nav-link">
              Chính sách
            </a>
          </nav>

          <div className="topbar-actions">
            <CustomerAccountMenu />
            <button
              type="button"
              className="btn-ghost"
              data-testid="order-tracker-btn"
              onClick={() => setIsOrdersOpen(true)}
            >
              <PackageSearch size={14} aria-hidden="true" /> Đơn hàng
            </button>
            <button
              type="button"
              className="btn-ghost cart-toggle-btn"
              data-testid="cart-toggle-btn"
              onClick={() => setIsCartOpen(true)}
            >
              <ShoppingCart size={14} aria-hidden="true" /> Giỏ hàng
              {cart.totalCount > 0 && (
                <span className="cart-badge" data-testid="cart-badge-count">
                  {cart.totalCount}
                </span>
              )}
            </button>
            <button
              type="button"
              className="btn-outline"
              data-chat-trigger="true"
              onClick={handleOpenChat}
            >
              <MessageCircle size={14} aria-hidden="true" /> Tư vấn trực tuyến
            </button>
          </div>
        </div>
      </header>

      <main className="workspace-container">
        <section id="collection" className="editorial-hero">
          <div className="hero-inner">
            <div>
              <div className="hero-eyebrow">
                <Sparkles size={13} aria-hidden="true" />
                Bộ sưu tập Xuân — Hè 2026
              </div>
              <h1 className="hero-title">
                Thời trang <em>tối giản</em>, chuẩn phom cho từng khoảnh khắc.
              </h1>
              <p className="hero-subtitle">
                Thiết kế tinh gọn trên nền chất liệu cotton compact, Oxford dệt mịn và denim
                chọn lọc. Miễn phí vận chuyển đơn từ 499.000đ và hỗ trợ tư vấn chọn size 24/7.
              </p>
              <div className="hero-actions">
                <a href="#catalog" className="btn-primary hero-cta-primary">
                  Khám phá sản phẩm
                </a>
                <button
                  type="button"
                  className="btn-outline hero-cta-secondary"
                  data-chat-trigger="true"
                  onClick={handleOpenChat}
                >
                  <MessageCircle size={15} aria-hidden="true" /> Tư vấn chọn size
                </button>
              </div>
            </div>

            <div className="hero-preview-frame" aria-label="Cam kết dịch vụ ATELIER 4">
              <div className="hero-preview-card">
                <div className="hero-preview-header">
                  <span className="hero-preview-title">
                    <ShoppingBag size={16} aria-hidden="true" /> Cam kết từ ATELIER 4
                  </span>
                  <span className="state-badge state-bot_active">Chính hãng</span>
                </div>

                <div className="hero-preview-list">
                  <div className="hero-preview-item">
                    <span className="hero-preview-icon" aria-hidden="true">
                      <ShieldCheck size={15} />
                    </span>
                    <div>
                      <h3>Chất liệu chọn lọc</h3>
                      <p>
                        100% cotton compact thoáng mát, sơ mi Oxford giữ phom và bền màu
                        sau nhiều lần giặt.
                      </p>
                    </div>
                  </div>

                  <div className="hero-preview-item">
                    <span className="hero-preview-icon" aria-hidden="true">
                      <Truck size={15} />
                    </span>
                    <div>
                      <h3>Giao nhanh toàn quốc</h3>
                      <p>
                        Nội thành 1–2 ngày, tỉnh thành 2–4 ngày; hỗ trợ thanh toán COD và
                        kiểm tra hàng trước khi nhận.
                      </p>
                    </div>
                  </div>

                  <div className="hero-preview-item">
                    <span className="hero-preview-icon" aria-hidden="true">
                      <RefreshCw size={15} />
                    </span>
                    <div>
                      <h3>Đổi size dễ dàng trong 7 ngày</h3>
                      <p>
                        Hỗ trợ đổi size hoặc hoàn tiền minh bạch, tư vấn trực tiếp cùng
                        nhân viên CSKH bất cứ lúc nào.
                      </p>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        <div id="catalog" className="storefront-section-wrap">
          <ProductCatalog
            onAskProduct={handleAskProduct}
            onSelectProduct={(product) => setSelectedProduct(product)}
            syncRevision={syncRevision}
          />
        </div>

        <section id="policy-faq" className="policy-strip-section">
          <div className="policy-strip-inner">
            <div className="policy-strip-head">
              <h2>Chính sách &amp; Hỗ trợ Khách hàng</h2>
              <p className="sub-meta">
                Cần giải đáp nhanh về vận chuyển, đổi trả hoặc đơn hàng? Chọn chủ đề bên dưới để được hỗ trợ ngay.
              </p>
            </div>

            <div className="policy-strip-grid">
              <article className="policy-card">
                <h3>Giao hàng &amp; Phí vận chuyển</h3>
                <p>
                  Tra cứu biểu phí giao hàng nội thành/toàn quốc, thời gian giao dự kiến
                  và chính sách thanh toán COD.
                </p>
                <button
                  type="button"
                  className="btn-outline policy-card-btn"
                  onClick={() => enqueuePrompt('Chính sách giao hàng bên shop thế nào?')}
                >
                  <Truck size={13} aria-hidden="true" /> Hỏi về giao hàng
                </button>
              </article>

              <article className="policy-card">
                <h3>Đổi trả &amp; Hoàn tiền</h3>
                <p>
                  Kiểm tra thời hạn đổi size/mẫu, điều kiện giữ nguyên tem mác và quy trình
                  hoàn tiền minh bạch.
                </p>
                <button
                  type="button"
                  className="btn-outline policy-card-btn"
                  onClick={() => enqueuePrompt('Điều kiện đổi trả hàng của shop ra sao?')}
                >
                  <RefreshCw size={13} aria-hidden="true" /> Hỏi về đổi trả
                </button>
              </article>

              <article className="policy-card">
                <h3>Hỗ trợ Đơn hàng &amp; CSKH 1:1</h3>
                <p>
                  Cần kiểm tra tình trạng đơn hàng cá nhân hoặc tư vấn chuyên sâu? Kết nối
                  trực tiếp với nhân viên chăm sóc khách hàng.
                </p>
                <button
                  type="button"
                  className="btn-outline policy-card-btn"
                  onClick={() => enqueuePrompt('Kiểm tra đơn hàng #DH102 giúp mình với')}
                >
                  <Headset size={13} aria-hidden="true" /> Tra cứu cùng CSKH
                </button>
              </article>
            </div>
          </div>
        </section>

        {customerAuth.ready && <ChatWidget
          key={customerAuth.chatEpoch}
          variant="floating"
          defaultCollapsed={true}
          openTrigger={chatOpenTrigger}
          faultConfig={faultConfig}
          syncRevision={syncRevision}
          onErrorNotice={setLastWidgetError}
          pendingPrompt={pendingPrompt}
          onPendingPromptConsumed={() => setPendingPrompt(null)}
          qaAction={qaAction}
          onQaActionConsumed={() => setQaAction(null)}
          onLastAttemptChange={setHasLastAttempt}
        />}

        <ProductDetailModal
          product={selectedProduct}
          onClose={() => setSelectedProduct(null)}
          onAddToCart={(item) => cart.addItem(item)}
          onBuyNow={handleBuyNow}
          onAskBot={handleAskProduct}
        />

        <CartCheckoutDrawer
          isOpen={isCartOpen}
          onClose={() => setIsCartOpen(false)}
          items={cart.items}
          subtotalVnd={cart.subtotalVnd}
          onUpdateQty={cart.updateQuantity}
          onRemoveItem={cart.removeItem}
          onClearCart={cart.clearCart}
          onOrderCreated={() => setSyncRevision((prev) => prev + 1)}
        />

        <OrderTrackerModal
          isOpen={isOrdersOpen}
          onClose={() => setIsOrdersOpen(false)}
          syncRevision={syncRevision}
          onAskOrderSupport={(orderCode) =>
            enqueuePrompt(`Đơn #${orderCode} giao đến đâu rồi shop?`)
          }
        />
      </main>
    </div>
  );
}

export default StorefrontApp;
