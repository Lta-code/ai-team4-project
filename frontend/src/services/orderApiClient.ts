import type { CreateOrderRequest, OrderDto, OrderStatus } from '../types/contracts';
import * as mockService from './mockBackendService';

export interface OrderApiClient {
  listOrders: () => Promise<OrderDto[]>;
  getOrderByCode: (orderCode: string) => Promise<OrderDto | null>;
  createOrder: (payload: CreateOrderRequest) => Promise<OrderDto>;
  updateOrderStatus: (
    staffUserId: string,
    orderCode: string,
    nextStatus: OrderStatus
  ) => Promise<OrderDto>;
}

// shortcut: currently backed by mockBackendService; swap to real REST endpoints (/api/v1/orders) when backend is connected
export const orderApiClient: OrderApiClient = {
  listOrders: () => mockService.listOrders(),
  getOrderByCode: (orderCode) => mockService.getOrderByCode(orderCode),
  createOrder: (payload) => mockService.createOrder(payload),
  updateOrderStatus: (staffUserId, orderCode, nextStatus) =>
    mockService.updateOrderStatus(staffUserId, orderCode, nextStatus)
};
