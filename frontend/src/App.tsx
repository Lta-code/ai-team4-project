import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ArrowRight,
  BrainCircuit,
  Columns,
  Headset,
  LayoutDashboard,
  MessageSquare,
  ShieldCheck,
  SlidersHorizontal,
  Sparkles,
  Store
} from 'lucide-react';
import type {
  ApiErrorResponse,
  CatalogProductDto,
  MockNetworkFaultConfig
} from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { getApiMode } from './services/chatApiClient';
import {
  ChatWidget,
  type PendingChatPrompt,
  type QaWidgetAction
} from './components/ChatWidget';
import { AdminDashboard } from './components/admin/AdminDashboard';
import { ProductCatalog } from './components/storefront/ProductCatalog';
import { QaSimulatorDrawer } from './components/qa/QaSimulatorDrawer';

type ViewMode = 'STOREFRONT' | 'SPLIT' | 'WIDGET_ONLY' | 'ADMIN_ONLY';

export default function App() {
  const apiMode = getApiMode();
  const [viewMode, setViewMode] = useState<ViewMode>('STOREFRONT');
  const [isQaOpen, setIsQaOpen] = useState<boolean>(false);
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);
  const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
  const [hasLastAttempt, setHasLastAttempt] = useState<boolean>(false);
  const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);
  const [chatOpenTrigger, setChatOpenTrigger] = useState<number>(0);

  const promptCounterRef = useRef<number>(0);
  const qaActionCounterRef = useRef<number>(0);
  const qaToggleRef = useRef<HTMLButtonElement | null>(null);

  useEffect(() => {
    setFaultConfig(getFaultConfig());
  }, [syncRevision]);

  const handleToggleFault = (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ): void => {
    const nextValue = !faultConfig[key];
    const patch: Partial<MockNetworkFaultConfig> = {};
    patch[key] = nextValue;
    const updated = updateFaultConfig(patch);
    setFaultConfig(updated);
  };

  const handleLatencyChange = (ms: number): void => {
    const updated = updateFaultConfig({ artificialLatencyMs: ms });
    setFaultConfig(updated);
  };

  const handleResetMockData = (): void => {
    resetAllMockData();
    setFaultConfig(getFaultConfig());
    setLastWidgetError(null);
    setPendingPrompt(null);
    setHasLastAttempt(false);
    setSyncRevision((prev) => prev + 1);
  };

  const enqueuePrompt = (text: string): void => {
    promptCounterRef.current += 1;
    setPendingPrompt({
      id: promptCounterRef.current,
      text
    });
    if (viewMode === 'ADMIN_ONLY') {
      setViewMode('STOREFRONT');
    }
  };

  const handleAskProduct = (product: CatalogProductDto): void => {
    enqueuePrompt(
      `Cho mình hỏi giá và tình trạng còn hàng của ${product.name} (${product.sku})?`
    );
  };

  const handleOpenAiChat = (): void => {
    if (viewMode === 'ADMIN_ONLY') {
      setViewMode('STOREFRONT');
    }
    setChatOpenTrigger((prev) => prev + 1);
  };

  const handleCloseQaDrawer = useCallback((): void => {
    setIsQaOpen(false);
    qaToggleRef.current?.focus();
  }, []);

  const triggerQaIdempotency = (type: 'REPLAY' | 'CONFLICT'): void => {
    qaActionCounterRef.current += 1;
    setQaAction({ id: qaActionCounterRef.current, type });
  };

  return (
    <div className="app-shell">
      <header className="editorial-topbar">
        <div className="editorial-topbar-inner">
          <a
            href="#ai-assistant"
            className="brand-mark"
            onClick={(e) => {
              if (viewMode !== 'STOREFRONT') {
                e.preventDefault();
                setViewMode('STOREFRONT');
              }
            }}
          >
            <span className="brand-icon-box" aria-hidden="true">
              <Sparkles size={15} />
            </span>
            <span>AI Team 4</span>
            <span className={`mode-pill mode-pill-${apiMode}`}>
              API: {apiMode.toUpperCase()}
            </span>
          </a>

          {viewMode === 'STOREFRONT' ? (
            <nav aria-label="Điều hướng chính" className="topbar-nav-links">
              <a href="#ai-assistant" className="topbar-nav-link">
                Trợ lý AI
              </a>
              <a href="#catalog" className="topbar-nav-link">
                Danh mục sản phẩm
              </a>
              <a href="#policy-faq" className="topbar-nav-link">
                Chính sách &amp; FAQ
              </a>
            </nav>
          ) : (
            <nav aria-label="Chế độ hiển thị màn hình" className="btn-group">
              <button
                type="button"
                className="mode-btn"
                onClick={() => setViewMode('STOREFRONT')}
              >
                <Store size={14} aria-hidden="true" /> Cửa hàng + AI
              </button>
              <button
                type="button"
                className={`mode-btn ${viewMode === 'SPLIT' ? 'active' : ''}`}
                onClick={() => setViewMode('SPLIT')}
              >
                <Columns size={14} aria-hidden="true" /> Song song
              </button>
              <button
                type="button"
                className={`mode-btn ${viewMode === 'WIDGET_ONLY' ? 'active' : ''}`}
                onClick={() => setViewMode('WIDGET_ONLY')}
              >
                <MessageSquare size={14} aria-hidden="true" /> Chỉ Chat
              </button>
              <button
                type="button"
                className={`mode-btn ${viewMode === 'ADMIN_ONLY' ? 'active' : ''}`}
                onClick={() => setViewMode('ADMIN_ONLY')}
              >
                <LayoutDashboard size={14} aria-hidden="true" /> Admin Console
              </button>
            </nav>
          )}

          <div className="topbar-actions">
            <button
              ref={qaToggleRef}
              type="button"
              className={`qa-toggle-btn ${isQaOpen ? 'active' : ''}`}
              data-testid="qa-drawer-toggle"
              aria-expanded={isQaOpen}
              aria-controls="qa-simulator-drawer"
              aria-label={isQaOpen ? 'Đóng bảng kiểm thử QA' : 'Mở bảng kiểm thử QA'}
              onClick={() => setIsQaOpen((prev) => !prev)}
            >
              <SlidersHorizontal size={14} aria-hidden="true" />
              {isQaOpen ? 'Ẩn QA Tools' : 'QA Tools'}
            </button>

            {viewMode === 'STOREFRONT' && (
              <>
                <button
                  type="button"
                  className="btn-ghost"
                  onClick={() => setViewMode('SPLIT')}
                  title="Mở song song Khách hàng & Nhân viên"
                >
                  <Columns size={14} aria-hidden="true" /> Song song
                </button>
                <button
                  type="button"
                  className="btn-outline"
                  onClick={() => setViewMode('ADMIN_ONLY')}
                >
                  Đăng nhập Nhân viên <ArrowRight size={14} aria-hidden="true" />
                </button>
              </>
            )}
          </div>
        </div>
      </header>

      <QaSimulatorDrawer
        isOpen={isQaOpen}
        onClose={handleCloseQaDrawer}
        apiMode={apiMode}
        faultConfig={faultConfig}
        onToggleFault={handleToggleFault}
        onLatencyChange={handleLatencyChange}
        onResetMockData={handleResetMockData}
        hasLastAttempt={hasLastAttempt}
        onTriggerIdempotencyReplay={() => triggerQaIdempotency('REPLAY')}
        onTriggerIdempotencyConflict={() => triggerQaIdempotency('CONFLICT')}
        lastWidgetError={lastWidgetError}
      />

      <main className="workspace-container">
        {viewMode === 'STOREFRONT' ? (
          <>
            <section id="ai-assistant" className="editorial-hero">
              <div className="hero-inner">
                <div>
                  <div className="hero-eyebrow">
                    <Sparkles size={13} aria-hidden="true" />
                    Trợ lý AI Tư vấn &amp; CSKH Thời gian thực
                  </div>
                  <h1 className="hero-title">
                    Tư vấn sản phẩm bằng <em>AI</em>, xác thực từ dữ liệu cửa hàng.
                  </h1>
                  <p className="hero-subtitle">
                    Hỏi ngay giá bán, tồn kho, size/màu và chính sách giao nhận từ dữ liệu
                    thực của cửa hàng; tự động chuyển nhân viên tư vấn khi cần hỗ trợ chuyên sâu.
                  </p>
                  <div className="hero-actions">
                    <button
                      type="button"
                      className="btn-primary hero-cta-primary"
                      data-chat-trigger="true"
                      onClick={handleOpenAiChat}
                    >
                      <Sparkles size={15} aria-hidden="true" /> Trải nghiệm AI ngay
                    </button>
                    <a
                      href="#catalog"
                      className="btn-outline hero-cta-secondary"
                    >
                      Xem danh mục sản phẩm
                    </a>
                  </div>
                </div>

                <div className="hero-preview-frame" aria-label="AI Live Preview">
                  <div className="hero-preview-card">
                    <div className="hero-preview-header">
                      <span className="hero-preview-title">
                        <BrainCircuit size={16} aria-hidden="true" /> AI Live Preview
                      </span>
                      <span className="state-badge state-bot_active">
                        {apiMode === 'real' ? 'fastText + Spring Boot' : 'Engine Ready'}
                      </span>
                    </div>

                    <div className="hero-preview-list">
                      <div className="hero-preview-item">
                        <span className="hero-preview-icon" aria-hidden="true">
                          <BrainCircuit size={15} />
                        </span>
                        <div>
                          <h3>Phân loại Intent (fastText)</h3>
                          <p>
                            Nhận diện ý định tìm sản phẩm, hỏi chi tiết SKU, chính sách
                            hoặc yêu cầu nhân viên kèm ngưỡng tin cậy.
                          </p>
                          <div className="hero-preview-tags">
                            <span className="hero-mono-chip">PRODUCT_SEARCH</span>
                            <span className="hero-mono-chip">PRODUCT_INFO</span>
                            <span className="hero-mono-chip">SHIPPING_POLICY</span>
                          </div>
                        </div>
                      </div>

                      <div className="hero-preview-item">
                        <span className="hero-preview-icon" aria-hidden="true">
                          <Sparkles size={15} />
                        </span>
                        <div>
                          <h3>Trích xuất Slot sản phẩm</h3>
                          <p>
                            Tự bóc tách danh mục, mức giá trần, kích cỡ, màu sắc và mã SKU để
                            truy vấn chính xác từ CSDL.
                          </p>
                          <div className="hero-preview-tags">
                            <span className="hero-mono-chip">maxPriceVnd</span>
                            <span className="hero-mono-chip">size</span>
                            <span className="hero-mono-chip">productCode</span>
                          </div>
                        </div>
                      </div>

                      <div className="hero-preview-item">
                        <span className="hero-preview-icon" aria-hidden="true">
                          <ShieldCheck size={15} />
                        </span>
                        <div>
                          <h3>An toàn &amp; Handoff nhân viên</h3>
                          <p>
                            Không bịa giá hay tồn kho khi thiếu dữ liệu; chuyển tức thì sang
                            nhân viên cho đơn hàng cá nhân (#DH) hoặc khi ML gián đoạn.
                          </p>
                          <div className="hero-preview-tags">
                            <span className="hero-mono-chip">ZERO HALLUCINATION</span>
                            <span className="hero-mono-chip">ATOMIC CLAIM 409</span>
                          </div>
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
                syncRevision={syncRevision}
              />
            </div>

            <section id="policy-faq" className="policy-strip-section">
              <div className="policy-strip-inner">
                <div className="policy-strip-head">
                  <h2>Chính sách &amp; Hỗ trợ Khách hàng</h2>
                  <p className="sub-meta">
                    Bấm hỏi nhanh để Trợ lý AI trích xuất chính sách chuẩn xác từ kho FAQ đang kích hoạt.
                  </p>
                </div>

                <div className="policy-strip-grid">
                  <article className="policy-card">
                    <h3>Giao hàng &amp; Phí vận chuyển</h3>
                    <p>
                      Tra cứu biểu phí giao hàng nội thành/toàn quốc, thời gian giao dự kiến
                      và hỗ trợ thanh toán COD.
                    </p>
                    <button
                      type="button"
                      className="btn-outline policy-card-btn"
                      onClick={() => enqueuePrompt('Chính sách giao hàng bên shop thế nào?')}
                    >
                      <Sparkles size={13} aria-hidden="true" /> Hỏi AI về giao hàng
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
                      <Sparkles size={13} aria-hidden="true" /> Hỏi AI về đổi trả
                    </button>
                  </article>

                  <article className="policy-card">
                    <h3>Kết nối Nhân viên CSKH 1:1</h3>
                    <p>
                      Các câu hỏi về mã đơn cá nhân (#DH) hoặc khiếu nại được chuyển thẳng sang
                      hàng đợi nhân viên xử lý thời gian thực.
                    </p>
                    <button
                      type="button"
                      className="btn-outline policy-card-btn"
                      onClick={() => enqueuePrompt('Kiểm tra đơn hàng #DH102 giúp mình với')}
                    >
                      <Headset size={13} aria-hidden="true" /> Chuyển nhân viên thử
                    </button>
                  </article>
                </div>
              </div>
            </section>

            <ChatWidget
              variant="floating"
              defaultCollapsed={true}
              openTrigger={chatOpenTrigger}
              faultConfig={faultConfig}
              syncRevision={syncRevision}
              onErrorNotice={(err) => setLastWidgetError(err)}
              pendingPrompt={pendingPrompt}
              onPendingPromptConsumed={() => setPendingPrompt(null)}
              qaAction={qaAction}
              onQaActionConsumed={() => setQaAction(null)}
              onLastAttemptChange={setHasLastAttempt}
            />
          </>
        ) : (
          <div className={`workspace-grid mode-${viewMode.toLowerCase()}`}>
            {(viewMode === 'SPLIT' || viewMode === 'WIDGET_ONLY') && (
              <ChatWidget
                variant="inline"
                defaultCollapsed={false}
                openTrigger={chatOpenTrigger}
                faultConfig={faultConfig}
                syncRevision={syncRevision}
                onErrorNotice={(err) => setLastWidgetError(err)}
                pendingPrompt={pendingPrompt}
                onPendingPromptConsumed={() => setPendingPrompt(null)}
                qaAction={qaAction}
                onQaActionConsumed={() => setQaAction(null)}
                onLastAttemptChange={setHasLastAttempt}
              />
            )}
            {(viewMode === 'SPLIT' || viewMode === 'ADMIN_ONLY') && (
              <AdminDashboard syncRevision={syncRevision} />
            )}
          </div>
        )}
      </main>
    </div>
  );
}
