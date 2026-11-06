import { http, HttpResponse, delay } from 'msw';
import { v4 as uuidv4 } from 'uuid';
import { mockProducts } from '../data/products';
import { mockFaqs } from '../data/faqs';
import type {
  Product,
  CreateProductRequest,
  UpdateProductRequest,
  Faq,
  CreateFaqRequest,
  UpdateFaqRequest,
} from '../../api/types';

// In-memory mutable copies
const products: Product[] = [...mockProducts];
const faqs: Faq[] = [...mockFaqs];

export const adminHandlers = [
  // GET /api/v1/products (public)
  http.get('/api/v1/products', async () => {
    await delay(300);
    return HttpResponse.json(products);
  }),

  // POST /api/v1/admin/products
  http.post('/api/v1/admin/products', async ({ request }) => {
    await delay(300);
    const body = (await request.json()) as CreateProductRequest;

    const newProduct: Product = {
      id: uuidv4(),
      ...body,
    };
    products.push(newProduct);
    return HttpResponse.json(newProduct, { status: 201 });
  }),

  // PATCH /api/v1/admin/products/:id
  http.patch('/api/v1/admin/products/:id', async ({ request, params }) => {
    await delay(300);
    const id = params['id'] as string;
    const idx = products.findIndex((p) => p.id === id);
    if (idx === -1) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'Sản phẩm không tồn tại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    const body = (await request.json()) as UpdateProductRequest;
    products[idx] = { ...products[idx], ...body };
    return HttpResponse.json(products[idx]);
  }),

  // GET /api/v1/admin/faqs
  http.get('/api/v1/admin/faqs', async () => {
    await delay(300);
    return HttpResponse.json(faqs);
  }),

  // POST /api/v1/admin/faqs
  http.post('/api/v1/admin/faqs', async ({ request }) => {
    await delay(300);
    const body = (await request.json()) as CreateFaqRequest;
    const now = new Date().toISOString();

    const newFaq: Faq = {
      id: uuidv4(),
      ...body,
      createdAt: now,
      updatedAt: now,
    };
    faqs.push(newFaq);
    return HttpResponse.json(newFaq, { status: 201 });
  }),

  // PATCH /api/v1/admin/faqs/:id
  http.patch('/api/v1/admin/faqs/:id', async ({ request, params }) => {
    await delay(300);
    const id = params['id'] as string;
    const idx = faqs.findIndex((f) => f.id === id);
    if (idx === -1) {
      return HttpResponse.json(
        { code: 'NOT_FOUND', message: 'FAQ không tồn tại', requestId: uuidv4() },
        { status: 404 },
      );
    }

    const body = (await request.json()) as UpdateFaqRequest;
    faqs[idx] = { ...faqs[idx], ...body, updatedAt: new Date().toISOString() };
    return HttpResponse.json(faqs[idx]);
  }),
];
