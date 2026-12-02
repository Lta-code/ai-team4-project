import type { CreateOrderRequest, OrderDto, OrderStatus, ProductDto } from '../types/contracts';
import * as mockService from './mockBackendService';
import { getApiMode } from './chatApiClient';
import { createRealChatApiClient } from './realChatApiClient';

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
  createOrder: async (payload) => {
    if (getApiMode() !== 'real') return mockService.createOrder(payload);
    const catalog = await createRealChatApiClient().getProducts();
    const products: ProductDto[] = catalog.map((product) => ({ ...product,
      category: product.category as ProductDto['category'], priceVnd: product.priceVnd ?? 0,
      price: product.price ?? undefined, stockQty: product.stockQty ?? 0
    }));
    return mockService.createOrder(payload, products);
  },
  updateOrderStatus: (staffUserId, orderCode, nextStatus) =>
    mockService.updateOrderStatus(staffUserId, orderCode, nextStatus)
};
