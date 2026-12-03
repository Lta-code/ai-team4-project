import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { StaffOrders } from './StaffOrders';
import { orderApiClient } from '../../services/orderApiClient';
import { ApiException, type OrderDto, type StaffUserDto } from '../../types/contracts';

vi.mock('../../services/orderApiClient', () => ({ orderApiClient: { listOrders: vi.fn(), updateOrderStatus: vi.fn() } }));
vi.mock('../../services/staffApiClient', () => ({ getDemoStaffAccounts: () => [{ id: 'mock-staff', role: 'STAFF' }] }));

const staff: StaffUserDto = { id: 'real-staff-uuid', email: 'staff@example.test', fullName: 'Staff QA', role: 'STAFF' };
const first: OrderDto = { id: 'qa-order-1', orderCode: 'QA701', customerName: 'Đặng Thảo', customerPhone: '0900111222', shippingAddress: 'Địa chỉ QA',
  items: [{ productId: 'p1', productCode: 'FP-QA', productName: 'Áo QA', variantSku: 'qa-m', color: 'Đen', size: 'M', unitPriceVnd: 249000, quantity: 2 }],
  subtotalVnd: 498000, shippingFeeVnd: 25000, totalVnd: 523000, paymentMethod: 'COD', paymentStatus: 'UNPAID', status: 'PENDING', createdAt: '', updatedAt: '' };
const second: OrderDto = { ...first, id: 'qa-order-2', orderCode: 'QA702', customerName: 'Lan QA', customerPhone: '0900111223',
  paymentMethod: 'BANK_QR', paymentStatus: 'PAID', status: 'DELIVERING' };
const list = vi.mocked(orderApiClient.listOrders);
const update = vi.mocked(orderApiClient.updateOrderStatus);

beforeEach(() => {
  vi.resetAllMocks();
  list.mockResolvedValue([first, second]);
  if (!HTMLDialogElement.prototype.showModal) HTMLDialogElement.prototype.showModal = function () { this.open = true; };
  if (!HTMLDialogElement.prototype.close) HTMLDialogElement.prototype.close = function () { this.open = false; };
});

async function openFirst() {
  const trigger = await screen.findByRole('button', { name: /Xem chi tiết đơn QA701/ });
  trigger.focus();
  fireEvent.click(trigger);
  return { trigger, dialog: screen.getByRole('dialog', { name: '#QA701' }) };
}

describe('Staff mock order management', () => {
  it('counts loaded orders and searches by normalized name, code and phone, including the Delivering filter', async () => {
    render(<StaffOrders staff={staff} />);
    const table = await screen.findByRole('table');
    expect(within(table).getAllByRole('row')).toHaveLength(3);
    const summary = screen.getByLabelText('Tóm tắt đơn hàng đã tải');
    expect(summary.textContent).toMatch(/Tổng đơn đã tải2/);
    const field = screen.getByRole('searchbox', { name: 'Tìm đơn hàng' });
    for (const query of ['dang thao', '#QA701', first.customerPhone]) {
      fireEvent.change(field, { target: { value: query } });
      expect(within(table).getByText('#QA701')).toBeVisible();
      expect(within(table).queryByText('#QA702')).not.toBeInTheDocument();
    }
    fireEvent.change(screen.getByRole('combobox', { name: 'Lọc trạng thái đơn hàng' }), { target: { value: 'DELIVERING' } });
    expect(screen.getByText('Không tìm thấy đơn hàng phù hợp.')).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Xóa bộ lọc' }));
    fireEvent.change(screen.getByRole('combobox', { name: 'Lọc trạng thái đơn hàng' }), { target: { value: 'DELIVERING' } });
    expect(screen.getByText('#QA702')).toBeVisible();
    expect(screen.queryByText('#QA701')).not.toBeInTheDocument();
    expect(list).toHaveBeenCalledTimes(1);
  });

  it('shows order details, focuses the close control and restores focus on Escape', async () => {
    render(<StaffOrders staff={staff} />);
    const { dialog, trigger } = await openFirst();
    expect(within(dialog).getByRole('button', { name: 'Đóng chi tiết đơn hàng' })).toHaveFocus();
    expect(within(dialog).getByText(first.shippingAddress)).toBeVisible();
    expect(within(dialog).getByText(first.customerPhone)).toBeVisible();
    expect(within(dialog).getByText('FP-QA')).toBeVisible();
    expect(within(dialog).getByText('Màu Đen · Cỡ M · SL 2')).toBeVisible();
    expect(within(dialog).getByText('Không có thông tin')).toBeVisible();
    fireEvent(dialog, new Event('cancel', { cancelable: true }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });

  it('reports load and update errors, and updates both drawer and table only after a confirmed mock response', async () => {
    list.mockRejectedValueOnce(new Error('test load error'));
    update.mockRejectedValueOnce(new ApiException(503, { code: 'ML_UNAVAILABLE', message: 'Chưa thể lưu đơn.', requestId: 'qa' }));
    let resolve!: (value: OrderDto) => void;
    update.mockImplementationOnce(() => new Promise(done => { resolve = done; }));
    render(<StaffOrders staff={staff} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải danh sách đơn hàng.');
    fireEvent.click(screen.getByRole('button', { name: 'Làm mới' }));
    const { dialog } = await openFirst();
    const select = within(dialog).getByRole('combobox', { name: 'Cập nhật trạng thái giao nhận' });
    fireEvent.change(select, { target: { value: 'DELIVERED' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu trạng thái' }));
    expect(await within(dialog).findByText('Chưa thể lưu đơn.')).toBeVisible();
    expect(within(dialog).getByText('Chờ xác nhận', { selector: 'span' })).toBeVisible();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu trạng thái' }));
    expect(within(dialog).getByRole('button', { name: 'Đang lưu…' })).toBeDisabled();
    await waitFor(() => expect(update).toHaveBeenLastCalledWith('mock-staff', first.orderCode, 'DELIVERED'));
    await act(async () => resolve({ ...first, status: 'DELIVERED', paymentStatus: 'PAID' }));
    await waitFor(() => expect(within(dialog).getByText('Đã cập nhật đơn #QA701.')).toBeVisible());
    expect(within(dialog).getByText('Đã giao', { selector: 'span' })).toBeVisible();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Đóng chi tiết đơn hàng' }));
    expect(within(screen.getByRole('row', { name: /QA701/ })).getByText('Đã giao')).toBeVisible();
  });

  it('opens the exact row for a duplicate code and prevents writes to another order', async () => {
    list.mockResolvedValue([first, { ...second, orderCode: first.orderCode }]);
    render(<StaffOrders staff={staff} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Xem chi tiết đơn QA701 · Lan QA' }));
    const dialog = screen.getByRole('dialog', { name: '#QA701' });
    expect(within(dialog).getByText('Lan QA')).toBeVisible();
    expect(within(dialog).getByText('Đang giao', { selector: 'span' })).toBeVisible();
    expect(within(dialog).getByRole('button', { name: 'Lưu trạng thái' })).toBeDisabled();
    expect(update).not.toHaveBeenCalled();
  });
});
