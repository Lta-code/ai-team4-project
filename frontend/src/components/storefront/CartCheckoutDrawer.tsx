import React, { useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  CreditCard,
  Minus,
  Plus,
  QrCode,
  ShoppingBag,
  Trash2,
  Truck,
  X
} from 'lucide-react';
import type { CartItem, OrderDto, PaymentMethod } from '../../types/contracts';
import { ApiException } from '../../types/contracts';
import { orderApiClient } from '../../services/orderApiClient';

export interface CartCheckoutDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  items: CartItem[];
  subtotalVnd: number;
  onUpdateQty: (variantSku: string, qty: number) => void;
  onRemoveItem: (variantSku: string) => void;
  onClearCart: () => void;
  onOrderCreated: (order: OrderDto) => void;
}

export const CartCheckoutDrawer: React.FC<CartCheckoutDrawerProps> = ({
  isOpen,
  onClose,
  items,
  subtotalVnd,
  onUpdateQty,
  onRemoveItem,
  onClearCart,
  onOrderCreated
}) => {
  const [customerName, setCustomerName] = useState<string>('');
  const [customerPhone, setCustomerPhone] = useState<string>('');
  const [shippingAddress, setShippingAddress] = useState<string>('');
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('COD');
  const [isSubmitting, setIsSubmitting] = useState<boolean>(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [createdOrder, setCreatedOrder] = useState<OrderDto | null>(null);

  if (!isOpen) {
    return null;
  }

  const shippingFeeVnd = items.length === 0 ? 0 : subtotalVnd >= 499000 ? 0 : 25000;
  const totalVnd = subtotalVnd + shippingFeeVnd;

  const handleCheckout = async (e: React.FormEvent): Promise<void> => {
    e.preventDefault();
    setErrorMsg(null);
    setIsSubmitting(true);
    try {
      const order = await orderApiClient.createOrder({
        customerName,
        customerPhone,
        shippingAddress,
        paymentMethod,
        items: items.map((item) => ({
          productId: item.productId,
          variantSku: item.variantSku,
          quantity: item.quantity
        }))
      });
      onClearCart();
      setCreatedOrder(order);
      onOrderCreated(order);
    } catch (err) {
      if (err instanceof ApiException) {
        setErrorMsg(err.payload.message);
      } else if (err instanceof Error) {
        setErrorMsg(err.message);
      } else {
        setErrorMsg('Không thể tạo đơn hàng. Vui lòng thử lại.');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div
      className="storefront-modal-backdrop drawer-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label="Giỏ hàng & Thanh toán"
      data-testid="cart-checkout-drawer"
      onClick={(e) => {
        if (e.target === e.currentTarget) {
          setCreatedOrder(null);
          onClose();
        }
      }}
    >
      <aside className="cart-drawer-panel">
        <div className="cart-drawer-header">
          <div className="header-icon-title">
            <ShoppingBag size={18} aria-hidden="true" />
            <strong>Giỏ hàng &amp; Thanh toán</strong>
          </div>
          <button
            type="button"
            className="storefront-modal-close static-close"
            aria-label="Đóng giỏ hàng"
            onClick={() => {
              setCreatedOrder(null);
              onClose();
            }}
          >
            <X size={18} aria-hidden="true" />
          </button>
        </div>

        {createdOrder ? (
          <div className="checkout-success-box" data-testid="checkout-success-box">
            <CheckCircle2 size={36} className="success-icon" aria-hidden="true" />
            <h3>Đặt hàng thành công!</h3>
            <p>
              Mã đơn hàng của bạn là{' '}
              <strong data-testid="created-order-code">#{createdOrder.orderCode}</strong>
            </p>
            <div className="checkout-success-meta">
              <div>Trạng thái: Đang chuẩn bị đơn</div>
              <div>
                Thanh toán:{' '}
                {createdOrder.paymentMethod === 'BANK_QR'
                  ? 'Đã thanh toán (Chuyển khoản QR)'
                  : 'Thanh toán khi nhận hàng (COD)'}
              </div>
              <div>Tổng tiền: {createdOrder.totalVnd.toLocaleString('vi-VN')}đ</div>
            </div>
            <button
              type="button"
              className="btn-primary"
              onClick={() => {
                setCreatedOrder(null);
                onClose();
              }}
            >
              Tiếp tục mua sắm
            </button>
          </div>
        ) : items.length === 0 ? (
          <div className="empty-state" data-testid="cart-empty-state">
            Giỏ hàng của bạn đang trống. Hãy chọn sản phẩm yêu thích để thêm vào giỏ nhé!
          </div>
        ) : (
          <div className="cart-drawer-body">
            <ul className="cart-items-list">
              {items.map((item) => (
                <li key={item.variantSku} className="cart-item-row">
                  <div className="cart-item-info">
                    <strong>{item.productName}</strong>
                    <span className="sub-meta">
                      {item.color} · Size {item.size} · {item.variantSku}
                    </span>
                    <span className="cart-item-price">
                      {item.unitPriceVnd.toLocaleString('vi-VN')}đ
                    </span>
                  </div>
                  <div className="cart-item-controls">
                    <div className="qty-stepper compact">
                      <button
                        type="button"
                        aria-label={`Giảm ${item.productName}`}
                        onClick={() => onUpdateQty(item.variantSku, item.quantity - 1)}
                      >
                        <Minus size={12} />
                      </button>
                      <span>{item.quantity}</span>
                      <button
                        type="button"
                        aria-label={`Tăng ${item.productName}`}
                        disabled={item.quantity >= item.maxStockQty}
                        onClick={() => onUpdateQty(item.variantSku, item.quantity + 1)}
                      >
                        <Plus size={12} />
                      </button>
                    </div>
                    <button
                      type="button"
                      className="btn-icon-danger"
                      aria-label={`Xóa ${item.productName}`}
                      onClick={() => onRemoveItem(item.variantSku)}
                    >
                      <Trash2 size={14} />
                    </button>
                  </div>
                </li>
              ))}
            </ul>

            <div className="cart-summary-box">
              <div className="summary-line">
                <span>Tạm tính</span>
                <span>{subtotalVnd.toLocaleString('vi-VN')}đ</span>
              </div>
              <div className="summary-line">
                <span>Phí vận chuyển {subtotalVnd >= 499000 ? '(Freeship)' : ''}</span>
                <span>
                  {shippingFeeVnd === 0
                    ? '0đ'
                    : `${shippingFeeVnd.toLocaleString('vi-VN')}đ`}
                </span>
              </div>
              <div className="summary-line total">
                <span>Tổng thanh toán</span>
                <strong>{totalVnd.toLocaleString('vi-VN')}đ</strong>
              </div>
            </div>

            <form className="checkout-form" onSubmit={handleCheckout}>
              <h4>Thông tin giao hàng</h4>
              <input
                type="text"
                placeholder="Họ và tên người nhận *"
                data-testid="checkout-name-input"
                value={customerName}
                onChange={(e) => setCustomerName(e.target.value)}
                required
              />
              <input
                type="tel"
                placeholder="Số điện thoại *"
                data-testid="checkout-phone-input"
                value={customerPhone}
                onChange={(e) => setCustomerPhone(e.target.value)}
                required
              />
              <textarea
                rows={2}
                placeholder="Địa chỉ giao hàng chi tiết *"
                data-testid="checkout-address-input"
                value={shippingAddress}
                onChange={(e) => setShippingAddress(e.target.value)}
                required
              />

              <h4>Phương thức thanh toán</h4>
              <div className="payment-methods-grid">
                <button
                  type="button"
                  data-testid="payment-cod-btn"
                  className={`payment-option ${paymentMethod === 'COD' ? 'active' : ''}`}
                  onClick={() => setPaymentMethod('COD')}
                >
                  <Truck size={15} aria-hidden="true" /> Thanh toán khi nhận (COD)
                </button>
                <button
                  type="button"
                  data-testid="payment-qr-btn"
                  className={`payment-option ${paymentMethod === 'BANK_QR' ? 'active' : ''}`}
                  onClick={() => setPaymentMethod('BANK_QR')}
                >
                  <CreditCard size={15} aria-hidden="true" /> Chuyển khoản QR
                </button>
              </div>

              {paymentMethod === 'BANK_QR' && (
                <div className="qr-mock-box" data-testid="qr-mock-box">
                  <QrCode size={42} aria-hidden="true" />
                  <div>
                    <strong>ATELIER 4 — Vietcombank</strong>
                    <div className="sub-meta">
                      STK: 1029384756 · Số tiền: {totalVnd.toLocaleString('vi-VN')}đ
                    </div>
                    <div className="sub-meta">
                      (Mô phỏng: Bấm Xác nhận đặt hàng để hoàn tất thanh toán)
                    </div>
                  </div>
                </div>
              )}

              {errorMsg && (
                <div className="alert-banner alert-error" role="alert">
                  <AlertTriangle size={15} aria-hidden="true" />
                  <span>{errorMsg}</span>
                </div>
              )}

              <button
                type="submit"
                className="btn-primary checkout-submit-btn"
                data-testid="checkout-submit-btn"
                disabled={isSubmitting}
              >
                {isSubmitting ? 'Đang xử lý...' : 'Xác nhận đặt hàng'}
              </button>
            </form>
          </div>
        )}
      </aside>
    </div>
  );
};
