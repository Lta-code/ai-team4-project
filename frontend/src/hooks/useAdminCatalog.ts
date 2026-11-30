import { useCallback, useEffect, useState } from 'react';
import type {
  ApiErrorResponse,
  FaqDto,
  FaqUpsertRequest,
  ProductDto,
  ProductUpsertRequest,
  StaffAuthSession
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import { type StaffApiClient, staffApiClient } from '../services/staffApiClient';

export interface UseAdminCatalogOptions {
  session: StaffAuthSession | null;
  staffClient?: StaffApiClient;
  syncRevision?: number;
  onSessionExpired?: (err: ApiErrorResponse) => void;
}

export interface UseAdminCatalogResult {
  isAdmin: boolean;
  products: ProductDto[];
  faqs: FaqDto[];
  isLoading: boolean;
  error: ApiErrorResponse | null;
  notice: string | null;
  clearFeedback: () => void;
  reloadCatalog: (opts?: { preserveFeedback?: boolean }) => Promise<void>;
  saveProduct: (payload: ProductUpsertRequest) => Promise<boolean>;
  toggleProductActive: (product: ProductDto) => Promise<void>;
  saveFaq: (payload: FaqUpsertRequest) => Promise<boolean>;
  toggleFaqActive: (faq: FaqDto) => Promise<void>;
}

export function useAdminCatalog(
  options: UseAdminCatalogOptions
): UseAdminCatalogResult {
  const {
    session,
    staffClient = staffApiClient,
    syncRevision = 0,
    onSessionExpired
  } = options;
  const isAdmin = session?.user.role === 'ADMIN';

  const [products, setProducts] = useState<ProductDto[]>([]);
  const [faqs, setFaqs] = useState<FaqDto[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const handleApiError = useCallback(
    (err: unknown): void => {
      if (!(err instanceof ApiException)) {
        return;
      }
      const safe = sanitizeSafeErrorForDisplay(err.payload);
      if (safe.code === 'SESSION_EXPIRED' && onSessionExpired) {
        onSessionExpired(safe);
        return;
      }
      setError(safe);
    },
    [onSessionExpired]
  );

  const clearFeedback = useCallback((): void => {
    setError(null);
    setNotice(null);
  }, []);

  const reloadCatalog = useCallback(
    async (opts?: { preserveFeedback?: boolean }): Promise<void> => {
      if (!session || session.user.role !== 'ADMIN') {
        setProducts([]);
        setFaqs([]);
        return;
      }
      if (!opts?.preserveFeedback) {
        setError(null);
      }
      setIsLoading(true);
      try {
        const [prodList, faqList] = await Promise.all([
          staffClient.listProducts(session),
          staffClient.listFaqs(session)
        ]);
        setProducts(prodList);
        setFaqs(faqList);
      } catch (err) {
        handleApiError(err);
      } finally {
        setIsLoading(false);
      }
    },
    [handleApiError, session, staffClient]
  );

  useEffect(() => {
    void reloadCatalog();
  }, [reloadCatalog, syncRevision]);

  const saveProduct = useCallback(
    async (payload: ProductUpsertRequest): Promise<boolean> => {
      if (!session) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        const saved = await staffClient.saveProduct(session, payload);
        setNotice(
          `Đã lưu sản phẩm [${saved.code}] ${saved.name} (isActive=${String(saved.isActive)}).`
        );
        await reloadCatalog({ preserveFeedback: true });
        return true;
      } catch (err) {
        handleApiError(err);
        return false;
      }
    },
    [handleApiError, reloadCatalog, session, staffClient]
  );

  const toggleProductActive = useCallback(
    async (product: ProductDto): Promise<void> => {
      await saveProduct({
        id: product.id,
        code: product.code,
        name: product.name,
        category: product.category,
        priceVnd: product.priceVnd,
        sizes: product.sizes,
        colors: product.colors,
        material: product.material,
        stockQty: product.stockQty,
        isActive: !product.isActive,
        description: product.description
      });
    },
    [saveProduct]
  );

  const saveFaq = useCallback(
    async (payload: FaqUpsertRequest): Promise<boolean> => {
      if (!session) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        const saved = await staffClient.saveFaq(session, payload);
        setNotice(
          `Đã lưu FAQ "${saved.title}" (${saved.subtopic}, isActive=${String(saved.isActive)}).`
        );
        await reloadCatalog({ preserveFeedback: true });
        return true;
      } catch (err) {
        handleApiError(err);
        return false;
      }
    },
    [handleApiError, reloadCatalog, session, staffClient]
  );

  const toggleFaqActive = useCallback(
    async (faq: FaqDto): Promise<void> => {
      await saveFaq({
        id: faq.id,
        intent: faq.intent,
        subtopic: faq.subtopic,
        title: faq.title,
        answerTemplate: faq.answerTemplate,
        keywords: faq.keywords,
        isActive: !faq.isActive
      });
    },
    [saveFaq]
  );

  return {
    isAdmin,
    products,
    faqs,
    isLoading,
    error,
    notice,
    clearFeedback,
    reloadCatalog,
    saveProduct,
    toggleProductActive,
    saveFaq,
    toggleFaqActive
  };
}
