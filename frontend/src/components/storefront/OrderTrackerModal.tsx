import React, { useEffect, useMemo, useState } from 'react';
import { Headset, PackageSearch, Search, X } from 'lucide-react';
import type { OrderDto, OrderStatus } from '../../types/contracts';
import { orderApiClient } from '../../services/orderApiClient';

const ORDER_STEPS: { status: OrderStatus; label: string }[] = [
  { status: 'PENDING', label: 'Chờ xác nhận' },
  { status: 'PREPARING', label: 'Đang chuẩn bị đơn' },
  { status: 'SHIPPING', label: 'Đang vận chuyển' },
  { status: 'DELIVERING', label: 'Đang giao hàng' },
  { status: 'DELIVERED', label: 'Đã giao' }
];

export interface OrderTrackerModalProps {
  isOpen: boolean;
  onClose: () => void;
  syncRevision: number;
  onAskOrderSupport: (orderCode: string) => void;
}

export const OrderTrackerModal: React.FC<OrderTrackerModalProps> = ({
  isOpen,
  onClose,
  syncRevision,
  onAskOrderSupport
}) => {
  const [orders, setOrders] = useState<OrderDto[]>([]);
  const [searchCode, setSearchCode] = useState<string>('');
  const [isLoading, setIsLoading] = useState<boolean>(false);

  useEffect(() => {
    if (!isOpen) return;
    let cancelled = false;
    setIsLoading(true);
    void orderApiClient
      .listOrders()
      .then((list) => {
        if (!cancelled) setOrders(list);
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isOpen, syncRevision]);

  const filteredOrders = useMemo(() => {
    const q = searchCode.trim().replace(/^#/, '').toUpperCase();
    if (!q) return orders;
    return orders.filter(
      (o) =>
        o.orderCode.toUpperCase().includes(q) ||
        o.customerPhone.includes(q) ||
        o.customerName.toUpperCase().includes(q)
    );
  }, [orders, searchCode]);

  if (!isOpen) {
    return null;
  }

  return (
    <div
      className="storefront-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label="Theo dõi đơn hàng"
      data-testid="order-tracker-modal"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="storefront-modal-card order-tracker-card">
        <button
          type="button"
          className="storefront-modal-close"
          aria-label="Đóng tra cứu đơn hàng"
          onClick={onClose}
        >
          <X size={18} aria-hidden="true" />
        </button>

        <div className="order-tracker-header">
          <PackageSearch size={20} aria-hidden="true" />
          <div>
            <h2>Theo dõi &amp; Tra cứu Đơn hàng</h2>
            <p className="sub-meta">
              Xem tiến trình chuẩn bị, vận chuyển, giao hàng và trạng thái thanh toán.
            </p>
          </div>
        </div>

        <label className="storefront-search order-search-bar">
          <Search size={14} aria-hidden="true" />
          <input
            type="search"
            placeholder="Nhập mã đơn (VD: DH101, DH102) hoặc SĐT..."
            data-testid="order-search-input"
            value={searchCode}
            onChange={(e) => setSearchCode(e.target.value)}
          />
        </label>

        {isLoading ? (
          <div className="empty-state">Đang tải danh sách đơn hàng...</div>
        ) : filteredOrders.length === 0 ? (
          <div className="empty-state">Không tìm thấy đơn hàng phù hợp.</div>
        ) : (
          <div className="orders-list">
            {filteredOrders.map((order) => {
              const currentStepIdx = ORDER_STEPS.findIndex(
                (s) => s.status === order.status
              );
              return (
                <article
                  key={order.id}
                  className="order-card"
                  data-testid={`order-card-${order.orderCode}`}
                >
                  <div className="order-card-head">
                    <div>
                      <strong>#{order.orderCode}</strong>
                      <span className="sub-meta"> · {order.customerName}</span>
                    </div>
                    <div className="order-badges">
                      <span
                        className={`pill ${
                          order.paymentStatus === 'PAID' ? 'pill-active' : 'pill-warning'
                        }`}
                      >
                        {order.paymentStatus === 'PAID'
                          ? 'Đã thanh toán'
                          : 'Chưa thanh toán (COD)'}
                      </span>
                      <span className="order-total">
                        {order.totalVnd.toLocaleString('vi-VN')}đ
                      </span>
                    </div>
                  </div>

                  <div className="order-steps-bar">
                    {ORDER_STEPS.map((step, idx) => (
                      <div
                        key={step.status}
                        className={`order-step ${idx <= currentStepIdx ? 'done' : ''} ${
                          idx === currentStepIdx ? 'current' : ''
                        }`}
                      >
                        <span className="order-step-dot" />
                        <span className="order-step-label">{step.label}</span>
                      </div>
                    ))}
                  </div>

                  <div className="order-items-mini">
                    {order.items.map((it) => (
                      <div key={`${order.id}-${it.variantSku}`} className="sub-meta">
                        • {it.productName} ({it.color} / {it.size}) × {it.quantity}
                      </div>
                    ))}
                  </div>

                  <div className="order-card-footer">
                    <span className="sub-meta">Giao tới: {order.shippingAddress}</span>
                    <button
                      type="button"
                      className="btn-secondary-xs"
                      onClick={() => {
                        onAskOrderSupport(order.orderCode);
                        onClose();
                      }}
                    >
                      <Headset size={13} aria-hidden="true" /> Hỏi tiến độ / Hỗ trợ
                    </button>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};
