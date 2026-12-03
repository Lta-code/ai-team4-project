import { useCallback, useEffect, useRef, useState, type FormEvent, type RefObject } from 'react';
import { AlertCircle, ArrowUpRight, CheckCircle2, ClipboardList, FlaskConical, LoaderCircle, Package, RefreshCw,
  Search, ShoppingBag, Truck, X } from 'lucide-react';
import { orderApiClient } from '../../services/orderApiClient';
import { getDemoStaffAccounts } from '../../services/staffApiClient';
import { subscribeCrossTabStateSync } from '../../services/mockBackendService';
import { ApiException, type OrderDto, type OrderStatus, type StaffUserDto } from '../../types/contracts';
import { formatVnd, searchKey, TimeLabel } from './StaffUi';

const delivery = {
  PENDING: { label: 'Chờ xác nhận', tone: 'warning' },
  PREPARING: { label: 'Đang chuẩn bị', tone: 'warning' },
  SHIPPING: { label: 'Đang vận chuyển', tone: 'info' },
  DELIVERING: { label: 'Đang giao', tone: 'info' },
  DELIVERED: { label: 'Đã giao', tone: 'success' }
} satisfies Record<OrderStatus, { label: string; tone: string }>;
const statuses = Object.keys(delivery) as OrderStatus[];
const paymentMethod = (order: OrderDto) => order.paymentMethod === 'BANK_QR' ? 'Chuyển khoản QR' : 'COD';
const paymentLabel = (order: OrderDto) => order.paymentStatus === 'PAID' ? 'Đã thanh toán' : 'Chưa thanh toán';
const info = (value?: string) => value?.trim() || 'Không có thông tin';
const firstOrderWithCode = (orders: OrderDto[], code: string) => orders.find(row => row.orderCode.toUpperCase() === code.toUpperCase());

function OrderStatusBadge({ status }: { status: OrderStatus }) {
  return <span className={`sw-pill sw-tone-${delivery[status].tone}`}>{delivery[status].label}</span>;
}

function OrderDetailDrawer({ order, updating, writable, error, success, fallbackFocus, onClose, onUpdate }: {
  order: OrderDto;
  updating: boolean;
  writable: boolean;
  error: string;
  success: string;
  fallbackFocus: RefObject<HTMLSelectElement>;
  onClose: () => void;
  onUpdate: (status: OrderStatus) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const closer = useRef<HTMLButtonElement>(null);
  const [nextStatus, setNextStatus] = useState(order.status);

  useEffect(() => {
    const element = dialog.current;
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    element?.showModal();
    closer.current?.focus();
    return () => {
      if (element?.open) element.close();
      (opener?.isConnected ? opener : fallbackFocus.current)?.focus();
    };
  }, [fallbackFocus]);

  useEffect(() => setNextStatus(order.status), [order.status]);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!updating && writable && nextStatus !== order.status) onUpdate(nextStatus);
  }

  return <dialog ref={dialog} className="sw-order-drawer" aria-labelledby="sw-order-title"
    onCancel={event => { event.preventDefault(); onClose(); }} onClick={event => {
      if (event.target === event.currentTarget) onClose();
    }}>
    <div className="sw-drawer-layout">
      <header className="sw-drawer-head">
        <div><span>Chi tiết đơn mô phỏng</span><h2 id="sw-order-title">#{order.orderCode}</h2></div>
        <button type="button" className="sw-icon-button" ref={closer} aria-label="Đóng chi tiết đơn hàng" onClick={onClose}><X size={20} /></button>
      </header>
      <div className="sw-drawer-scroll">
        <section><h3>Thông tin giao hàng</h3>
          <dl className="sw-definitions"><dt>Khách hàng</dt><dd>{info(order.customerName)}</dd><dt>Số điện thoại</dt><dd>{info(order.customerPhone)}</dd>
            <dt>Địa chỉ</dt><dd>{info(order.shippingAddress)}</dd><dt>Ngày đặt</dt><dd><TimeLabel value={order.createdAt} full />{!Number.isFinite(Date.parse(order.createdAt)) && 'Không có thông tin'}</dd></dl>
        </section>
        <section><h3>Sản phẩm</h3>
          {order.items.length ? <ul className="sw-order-items">{order.items.map(item => <li key={item.variantSku}>
            <div><strong>{info(item.productName)}</strong><span className="sw-code">{info(item.productCode)}</span>
              <small>Màu {info(item.color)} · Cỡ {info(item.size)} · SL {item.quantity}</small></div>
            <strong>{formatVnd(item.unitPriceVnd * item.quantity)}</strong>
          </li>)}</ul> : <p>Không có thông tin sản phẩm.</p>}
        </section>
        <section><h3>Thanh toán</h3>
          <dl className="sw-definitions"><dt>Phương thức</dt><dd>{paymentMethod(order)}</dd><dt>Thanh toán</dt><dd>{paymentLabel(order)}</dd>
            <dt>Tạm tính</dt><dd>{formatVnd(order.subtotalVnd)}</dd><dt>Phí giao hàng</dt><dd>{formatVnd(order.shippingFeeVnd)}</dd>
            <dt>Tổng tiền</dt><dd><strong>{formatVnd(order.totalVnd)}</strong></dd><dt>Giao nhận</dt><dd><OrderStatusBadge status={order.status} /></dd></dl>
        </section>
      </div>
      <form className="sw-drawer-footer" onSubmit={submit}>
        {error && <p className="sw-text-error" role="alert">{error}</p>}
        {success && <p className="sw-text-success" role="status">{success}</p>}
        {!writable && <p>Mã đơn bị trùng. Bản ghi này chỉ có thể xem trong dữ liệu mô phỏng.</p>}
        <label htmlFor="sw-order-next-status">Cập nhật trạng thái giao nhận</label>
        <div><select id="sw-order-next-status" value={nextStatus} disabled={updating || !writable} onChange={event => setNextStatus(event.target.value as OrderStatus)}>
          {statuses.map(status => <option key={status} value={status}>{delivery[status].label}</option>)}
        </select><button type="submit" className="sw-button sw-primary" disabled={updating || !writable || nextStatus === order.status}>
          {updating ? <><LoaderCircle size={16} className="sw-spin" /> Đang lưu…</> : 'Lưu trạng thái'}
        </button></div>
      </form>
    </div>
  </dialog>;
}

export function StaffOrders({ staff }: { staff: StaffUserDto }) {
  const [orders, setOrders] = useState<OrderDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [updateError, setUpdateError] = useState('');
  const [success, setSuccess] = useState('');
  const [updating, setUpdating] = useState(false);
  const [selected, setSelected] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<OrderStatus | 'ALL'>('ALL');
  const requestId = useRef(0);
  const pendingUpdate = useRef(false);
  const orderFilter = useRef<HTMLSelectElement>(null);

  const refresh = useCallback(async () => {
    if (pendingUpdate.current) return;
    const current = ++requestId.current;
    setLoading(true);
    setLoadError('');
    try {
      const list = await orderApiClient.listOrders();
      if (current === requestId.current) setOrders(list);
    } catch (error) {
      if (current === requestId.current) setLoadError(error instanceof ApiException ? error.payload.message : 'Không thể tải danh sách đơn hàng.');
    } finally {
      if (current === requestId.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
    const unsubscribe = subscribeCrossTabStateSync(() => { void refresh(); });
    return () => { unsubscribe(); requestId.current++; };
  }, [refresh]);

  const order = orders.find(row => row.id === selected);
  const writable = !!order && firstOrderWithCode(orders, order.orderCode)?.id === order.id;
  const clearFeedback = () => { setUpdateError(''); setSuccess(''); };
  const pick = (id: string) => { clearFeedback(); setSelected(id); };

  async function update(status: OrderStatus) {
    if (!order || !writable || pendingUpdate.current || staff.role !== 'STAFF') return;
    // Real Staff UUIDs and the browser-only order fixtures have separate namespaces.
    const demoStaff = getDemoStaffAccounts().filter(account => account.role === 'STAFF');
    const actor = demoStaff.find(account => account.id === staff.id) ?? demoStaff[0];
    clearFeedback();
    if (!actor) { setUpdateError('Chưa có tài khoản nhân viên cho dữ liệu đơn mô phỏng.'); return; }

    pendingUpdate.current = true;
    setUpdating(true);
    try {
      // The Mock Order service updates the first matching code. Check the current actor's selected row against that contract.
      const latest = await orderApiClient.listOrders();
      if (firstOrderWithCode(latest, order.orderCode)?.id !== order.id) {
        setOrders(latest);
        setUpdateError('Danh sách đơn đã thay đổi. Vui lòng chọn lại đơn để cập nhật.');
        return;
      }
      const updated = await orderApiClient.updateOrderStatus(actor.id, order.orderCode, status);
      // Prevent an earlier read from overwriting the service's confirmed update.
      requestId.current++;
      setLoading(false);
      setOrders(latest.map(row => row.id === updated.id ? updated : row));
      if (updated.id !== order.id) {
        setUpdateError('Dịch vụ trả về bản ghi khác mã định danh. Vui lòng kiểm tra lại danh sách.');
        return;
      }
      setSuccess(`Đã cập nhật đơn #${updated.orderCode}.`);
    } catch (error) {
      setUpdateError(error instanceof ApiException ? error.payload.message : 'Không thể cập nhật trạng thái đơn.');
    } finally {
      pendingUpdate.current = false;
      setUpdating(false);
    }
  }

  const term = searchKey(query);
  const visible = orders.filter(row => (filter === 'ALL' || row.status === filter)
    && searchKey(`#${row.orderCode} ${row.customerName} ${row.customerPhone}`).includes(term));
  const metrics = [
    { label: 'Tổng đơn đã tải', value: orders.length, icon: ClipboardList, tone: 'neutral' },
    { label: 'Đang chuẩn bị', value: orders.filter(row => row.status === 'PREPARING').length, icon: Package, tone: 'warning' },
    { label: 'Đang vận chuyển', value: orders.filter(row => row.status === 'SHIPPING').length, icon: Truck, tone: 'info' },
    { label: 'Đã giao', value: orders.filter(row => row.status === 'DELIVERED').length, icon: CheckCircle2, tone: 'success' }
  ];

  return <main id="staff-main" className="sw-orders" tabIndex={-1}>
    <div className="sw-orders-head">
      <div><h2>Đơn hàng</h2><p>Theo dõi đơn hàng và trạng thái giao nhận</p></div>
      <button type="button" className="sw-button" onClick={() => { void refresh(); }} disabled={loading || updating}>
        <RefreshCw size={16} className={loading ? 'sw-spin' : undefined} /> Làm mới
      </button>
    </div>
    <p className="sw-pill sw-tone-warning sw-demo-label"><FlaskConical size={15} aria-hidden="true" /> Dữ liệu đơn hàng mô phỏng</p>
    <dl className="sw-order-metrics" aria-label="Tóm tắt đơn hàng đã tải">
      {metrics.map(({ label, value, icon: Icon, tone }) => <div key={label}>
        <span className={`sw-metric-icon sw-tone-${tone}`}><Icon size={19} aria-hidden="true" /></span>
        <dt>{label}</dt><dd>{!orders.length && (loading || loadError) ? '—' : value}</dd>
      </div>)}
    </dl>
    <section className="sw-order-table-panel" aria-labelledby="sw-order-list-title">
      <div className="sw-order-table-head"><div><h3 id="sw-order-list-title">Danh sách đơn hàng</h3><p>{visible.length} đơn đang hiển thị</p></div>
        <div className="sw-order-filters">
          <div className="sw-search"><Search size={16} aria-hidden="true" /><input type="search" aria-label="Tìm đơn hàng"
            placeholder="Tìm mã đơn, tên khách hoặc SĐT…" value={query} onChange={event => setQuery(event.target.value)} /></div>
          <select ref={orderFilter} aria-label="Lọc trạng thái đơn hàng" value={filter} onChange={event => setFilter(event.target.value as OrderStatus | 'ALL')}>
            <option value="ALL">Tất cả trạng thái</option>{statuses.map(status => <option key={status} value={status}>{delivery[status].label}</option>)}
          </select>
          {(query || filter !== 'ALL') && <button type="button" className="sw-button" onClick={() => { setQuery(''); setFilter('ALL'); }}>Xóa bộ lọc</button>}
        </div>
      </div>
      {loadError && <div className="sw-alert" role="alert"><AlertCircle size={17} />{loadError}</div>}
      {success && !order && <div className="sw-alert sw-alert-success" role="status"><CheckCircle2 size={17} />{success}</div>}
      {loading && !orders.length ? <div className="sw-order-empty" role="status"><LoaderCircle size={27} className="sw-spin" /><p>Đang tải đơn hàng…</p></div>
        : visible.length ? <div className="sw-table-scroll"><table>
          <thead><tr>{['Mã đơn', 'Khách hàng', 'Sản phẩm', 'Tổng tiền', 'Thanh toán', 'Giao nhận', 'Thao tác'].map(label => <th scope="col" key={label}>{label}</th>)}</tr></thead>
          <tbody>{visible.map(row => <tr key={row.id} className={selected === row.id ? 'sw-order-selected' : undefined}>
            <th scope="row" className="sw-code">#{row.orderCode}</th>
            <td><strong>{info(row.customerName)}</strong>{row.customerPhone && <small>{row.customerPhone}</small>}</td>
            <td>{row.items.reduce((sum, item) => sum + item.quantity, 0)} sản phẩm</td>
            <td className="sw-money">{formatVnd(row.totalVnd)}</td><td>{paymentMethod(row)}<small>{paymentLabel(row)}</small></td>
            <td><OrderStatusBadge status={row.status} /></td>
            <td><button type="button" className="sw-button sw-order-detail-button" aria-label={`Xem chi tiết đơn ${row.orderCode} · ${info(row.customerName)}`} onClick={() => pick(row.id)}>
              Chi tiết <ArrowUpRight size={14} aria-hidden="true" /></button></td>
          </tr>)}</tbody>
        </table></div> : !loadError && <div className="sw-order-empty"><ShoppingBag size={29} aria-hidden="true" />
          <p>{orders.length ? 'Không tìm thấy đơn hàng phù hợp.' : 'Chưa có đơn hàng nào.'}</p></div>}
    </section>
    {order && <OrderDetailDrawer key={order.id} order={order} updating={updating} writable={writable}
      error={updateError} success={success} fallbackFocus={orderFilter}
      onClose={() => setSelected(null)} onUpdate={status => { void update(status); }} />}
  </main>;
}
