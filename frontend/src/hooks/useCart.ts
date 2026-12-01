import { useCallback, useEffect, useMemo, useState } from 'react';
import type { CartItem } from '../types/contracts';

const CART_STORAGE_KEY = 'ai_team4_cart_v1';

function readStoredCart(): CartItem[] {
  try {
    const raw = window.localStorage?.getItem(CART_STORAGE_KEY);
    if (!raw) {
      return [];
    }
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as CartItem[]) : [];
  } catch (_err) {
    return [];
  }
}

export function useCart() {
  const [items, setItems] = useState<CartItem[]>(() => readStoredCart());

  useEffect(() => {
    try {
      window.localStorage?.setItem(CART_STORAGE_KEY, JSON.stringify(items));
    } catch (_err) {
      // ignore storage errors
    }
  }, [items]);

  const addItem = useCallback((newItem: CartItem): void => {
    setItems((prev) => {
      const existing = prev.find((i) => i.variantSku === newItem.variantSku);
      if (existing) {
        return prev.map((i) =>
          i.variantSku === newItem.variantSku
            ? Object.assign({}, i, {
                quantity: Math.min(newItem.maxStockQty, i.quantity + newItem.quantity)
              })
            : i
        );
      }
      return prev.concat([newItem]);
    });
  }, []);

  const updateQuantity = useCallback((variantSku: string, quantity: number): void => {
    setItems((prev) =>
      prev
        .map((i) =>
          i.variantSku === variantSku
            ? Object.assign({}, i, {
                quantity: Math.min(i.maxStockQty, Math.max(0, quantity))
              })
            : i
        )
        .filter((i) => i.quantity > 0)
    );
  }, []);

  const removeItem = useCallback((variantSku: string): void => {
    setItems((prev) => prev.filter((i) => i.variantSku !== variantSku));
  }, []);

  const clearCart = useCallback((): void => {
    setItems([]);
  }, []);

  const totalCount = useMemo(
    () => items.reduce((sum, item) => sum + item.quantity, 0),
    [items]
  );

  const subtotalVnd = useMemo(
    () => items.reduce((sum, item) => sum + item.unitPriceVnd * item.quantity, 0),
    [items]
  );

  return {
    items,
    totalCount,
    subtotalVnd,
    addItem,
    updateQuantity,
    removeItem,
    clearCart
  };
}
