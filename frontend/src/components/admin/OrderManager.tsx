import React, { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, ClipboardList, RefreshCw } from 'lucide-react';
import type { OrderDto, OrderStatus } from '../../types/contracts';
import { ApiException } from '../../types/contracts';
import { orderApiClient } from '../../services/orderApiClient';

const STATUS_OPTIONS: { value: OrderStatus; label: string }[] = [
  { value: 'PENDING', label: 'Chờ xác nhận' },
  { value: 'PREPARING', label: 'Đang chuẩn bị đơn' },
  { value: 'SHIPPING', label: 'Đang vận chuyển' },
  { value: 'DELIVERING', label: 'Đang giao hàng' },
  { value: 'DELIVERED', label: 'Đã giao' }
];

export interface OrderManagerProps {
  staffUserId: string;
  syncRevision: number;
}

export const OrderManager: React.FC<OrderManagerProps> = ({
  staffUserId,
  syncRevision
}) => {
  const [orders, setOrders] = useState<OrderDto[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [updatingCode, setUpdatingCode] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const loadOrders = useCallback(async (): Promise<void> => {
    setIsLoading(true);
    setErrorMsg(null);
    try {
      const list = await orderApiClient.listOrders();
      setOrders(list);
    } catch (err) {
      setErrorMsg(
        err instanceof ApiException ? err.payload.message : 'Không thể tải danh sách đơn hàng.'
      );
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadOrders();
  }, [loadOrders, syncRevision]);

  const handleStatusChange = async (
    orderCode: string,
    nextStatus: OrderStatus
  ): Promise<void> => {
    setUpdatingCode(orderCode);
    setErrorMsg(null);
    try {
      const updated = await orderApiClient.updateOrderStatus(
        staffUserId,
        orderCode,
        nextStatus
      );
      setOrders((prev) =>
        prev.map((o) => (o.orderCode === updated.orderCode ? updated : o))
      );
    } catch (err) {
      setErrorMsg(
        err instanceof ApiException
          ? err.payload.message
          : 'Không thể cập nhật trạng thái đơn.'
      );
    } finally {
      setUpdatingCode(null);
    }
  };

  return (
    <div className="catalog-manager" data-testid="admin-order-manager">
      <div className="manager-header">
        <div>
          <h3>Quản lý Đơn hàng &amp; Trạng thái giao nhận ({orders.length})</h3>
          <div className="sub-meta">
            Cập nhật trạng thái 4 bước: Đang chuẩn bị → Đang vận chuyển → Đang giao → Đã giao.
          </div>
        </div>
        <button
          type="button"
          className="btn-secondary-xs"
          onClick={() => void loadOrders()}
          disabled={isLoading}
        >
          <RefreshCw size={12} aria-hidden="true" /> Tải lại
        </button>
      </div>

      {errorMsg && (
        <div className="alert-banner alert-error" role="alert">
          <AlertTriangle size={15} aria-hidden="true" />
          <span>{errorMsg}</span>
        </div>
      )}

      {isLoading ? (
        <div className="empty-state">Đang tải đơn hàng...</div>
      ) : orders.length === 0 ? (
        <div className="empty-state">Chưa có đơn hàng nào.</div>
      ) : (
        <div className="admin-orders-list">
          {orders.map((order) => (
            <article
              key={order.id}
              className="admin-order-card"
              data-testid={`admin-order-${order.orderCode}`}
            >
              <div className="admin-order-top">
                <div className="header-icon-title">
                  <ClipboardList size={15} aria-hidden="true" />
                  <strong>#{order.orderCode}</strong>
                  <span>— {order.customerName}</span>
                  <span className="sub-meta">({order.customerPhone})</span>
                </div>
                <div className="btn-group">
                  <span
                    className={`pill ${
                      order.paymentStatus === 'PAID' ? 'pill-active' : 'pill-warning'
                    }`}
                  >
                    {order.paymentMethod === 'BANK_QR' ? 'QR' : 'COD'} ·{' '}
                    {order.paymentStatus === 'PAID' ? 'Đã thanh toán' : 'Chưa thanh toán'}
                  </span>
                  <strong>{order.totalVnd.toLocaleString('vi-VN')}đ</strong>
                </div>
              </div>

              <div className="sub-meta">Địa chỉ: {order.shippingAddress}</div>

              <div className="admin-order-items">
                {order.items.map((it) => (
                  <span key={`${order.id}-${it.variantSku}`} className="attr-chip">
                    {it.productCode} ({it.color}/{it.size}) × {it.quantity}
                  </span>
                ))}
              </div>

              <div className="admin-order-status-row">
                <label htmlFor={`order-status-${order.orderCode}`} className="sub-meta">
                  Trạng thái hiện tại:
                </label>
                <select
                  id={`order-status-${order.orderCode}`}
                  data-testid={`order-status-select-${order.orderCode}`}
                  value={order.status}
                  disabled={updatingCode === order.orderCode}
                  onChange={(e) =>
                    void handleStatusChange(
                      order.orderCode,
                      e.target.value as OrderStatus
                    )
                  }
                >
                  {STATUS_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
};
