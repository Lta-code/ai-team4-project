import type {
  ConversationSummaryDto,
  FaqDto,
  HandoffEventDto,
  MessageDto,
  OrderDto,
  ProductCategory,
  ProductDto,
  ProductVariantDto,
  StaffUserDto
} from '../types/contracts';
import rawCatalog from './productsClothing.json';

const CATEGORY_MAP: Record<string, ProductCategory> = {
  'Áo thun': 'ao_thun',
  'Áo sơ mi': 'so_mi',
  'Áo polo': 'ao_polo',
  'Áo khoác': 'ao_khoac',
  'Quần jeans': 'quan_jeans',
  'Quần kaki': 'quan_kaki',
  'Quần short': 'quan_short',
  'Váy': 'vay',
  'Đồ thể thao': 'do_the_thao',
  'Hoodie': 'hoodie'
};

export const INITIAL_PRODUCTS: ProductDto[] = rawCatalog.products.map((raw) => {
  const variants: ProductVariantDto[] = rawCatalog.variants
    .filter((v) => v.product_id === raw.product_id)
    .map((v) => ({
      sku: v.sku,
      color: v.color,
      size: v.size,
      priceVnd: v.price,
      stockQty: v.stock_quantity,
      imageUrl: v.variant_image_url || raw.image_url
    }));

  const aliases = rawCatalog.aliases
    .filter((a) => a.product_id === raw.product_id)
    .map((a) => a.alias);

  const sizes = Array.from(new Set(variants.map((v) => v.size)));
  const colors = Array.from(new Set(variants.map((v) => v.color)));
  const minPrice =
    variants.length > 0 ? Math.min(...variants.map((v) => v.priceVnd)) : 0;
  const totalStock = variants.reduce((sum, v) => sum + v.stockQty, 0);

  return {
    id: `prod_${raw.product_id.toLowerCase()}`,
    code: raw.product_id,
    sku: raw.product_id,
    name: raw.product_name,
    category: CATEGORY_MAP[raw.category] ?? 'ao_thun',
    priceVnd: minPrice,
    price: minPrice,
    sizes,
    colors,
    material: raw.material,
    attributes: {
      sizes,
      colors,
      material: raw.material,
      description: raw.description
    },
    stockQty: totalStock,
    isActive: true,
    description: raw.description,
    imageUrl: raw.image_url,
    variants,
    aliases,
    style: raw.style,
    genderTarget: raw.gender_target,
    season: raw.season,
    specifications: raw.specifications
  };
});

export const INITIAL_FAQS: FaqDto[] = [
  {
    id: 'faq_01',
    intent: 'SHIPPING_POLICY',
    subtopic: 'SHIPPING_FEE',
    title: 'Phí giao hàng tiêu chuẩn & Miễn phí vận chuyển',
    answerTemplate:
      'Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
    keywords: ['phí ship', 'phí giao hàng', 'freeship', 'miễn phí vận chuyển'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_02',
    intent: 'SHIPPING_POLICY',
    subtopic: 'DELIVERY_TIME',
    title: 'Thời gian giao hàng dự kiến',
    answerTemplate:
      'Thời gian giao hàng từ 1-2 ngày làm việc đối với nội thành TP.HCM/Hà Nội và 3-5 ngày làm việc đối với các tỉnh thành khác.',
    keywords: ['bao lâu', 'mấy ngày', 'thời gian giao', 'khi nào nhận'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_03',
    intent: 'SHIPPING_POLICY',
    subtopic: 'COD_POLICY',
    title: 'Chính sách thanh toán khi nhận hàng (COD) & Kiểm hàng',
    answerTemplate:
      'Shop hỗ trợ thanh toán COD toàn quốc và cho phép đồng kiểm ngoại quan (kiểm tra đúng mẫu, đúng size, không rách) trước khi thanh toán.',
    keywords: ['cod', 'thu hộ', 'kiểm hàng', 'thanh toán khi nhận'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_04',
    intent: 'RETURN_POLICY',
    subtopic: 'RETURN_TIMEFRAME',
    title: 'Thời hạn hỗ trợ đổi size / đổi trả sản phẩm',
    answerTemplate:
      'Khách hàng được hỗ trợ đổi size hoặc đổi sản phẩm lỗi trong vòng 07 ngày kể từ ngày nhận hàng thành công.',
    keywords: ['mấy ngày', 'bao nhiêu ngày', 'thời hạn đổi trả'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_05',
    intent: 'RETURN_POLICY',
    subtopic: 'RETURN_CONDITION',
    title: 'Điều kiện sản phẩm đủ chuẩn đổi trả',
    answerTemplate:
      'Sản phẩm đổi trả cần còn nguyên tem mác, chưa qua giặt ủi, không dính mùi lạ hoặc hư hỏng do tác động bên ngoài.',
    keywords: ['điều kiện đổi trả', 'còn tem', 'chưa giặt', 'nhãn mác'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_06',
    intent: 'RETURN_POLICY',
    subtopic: 'REFUND_METHOD',
    title: 'Hình thức & Thời gian hoàn tiền',
    answerTemplate:
      'Shop hoàn tiền qua chuyển khoản ngân hàng hoặc ví điện tử trong 24-48 giờ làm việc sau khi kho xác nhận đã nhận lại hàng.',
    keywords: ['hoàn tiền', 'chuyển khoản', 'tiền về'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  }
];

export const INITIAL_STAFF_USERS: StaffUserDto[] = [
  {
    id: 'STAFF_01',
    fullName: 'Nguyễn Minh Khoa',
    email: 'khoa.staff@team4shop.vn',
    role: 'STAFF'
  },
  {
    id: 'ADMIN_01',
    fullName: 'Lê Trí Anh',
    email: 'trianh.admin@team4shop.vn',
    role: 'ADMIN'
  }
];

export function createInitialConversations(): ConversationSummaryDto[] {
  return [
    {
      id: 'conv_seed_wait_01',
      customerSessionId: 'sess_seed_wait_01',
      guestDisplayName: 'Khách hàng #098',
      state: 'WAITING_AGENT',
      assignedStaffId: null,
      assignedStaffName: null,
      lastSeq: 2,
      lastMessagePreview: 'Đơn hàng #DH102 của mình giao tới đâu rồi shop?',
      lastIntent: 'HUMAN_SUPPORT',
      lastDecision: 'HANDOFF',
      unreadForStaff: 1,
      updatedAt: '2026-10-26T09:10:00.000Z'
    },
    {
      id: 'conv_seed_closed_02',
      customerSessionId: 'sess_seed_closed_02',
      guestDisplayName: 'Khách hàng #097',
      state: 'CLOSED',
      assignedStaffId: 'STAFF_01',
      assignedStaffName: 'Nguyễn Minh Khoa',
      lastSeq: 3,
      lastMessagePreview: 'Nhân viên đã đóng hội thoại (Đã hoàn tất tư vấn).',
      lastIntent: 'SHIPPING_POLICY',
      lastDecision: 'AUTO_REPLY',
      unreadForStaff: 0,
      updatedAt: '2026-10-26T08:40:00.000Z'
    }
  ];
}

export function createInitialMessages(): Record<string, MessageDto[]> {
  return {
    conv_seed_wait_01: [
      {
        id: 'msg_seed_1',
        conversationId: 'conv_seed_wait_01',
        seq: 1,
        clientMessageId: 'seed_cli_1',
        senderType: 'CUSTOMER',
        senderName: 'Khách hàng #098',
        content: 'Đơn hàng #DH102 của mình giao tới đâu rồi shop?',
        createdAt: '2026-10-26T09:09:50.000Z',
        prediction: {
          id: 'pred_seed_1',
          messageId: 'msg_seed_1',
          intent: 'HUMAN_SUPPORT',
          subtopic: null,
          confidence: 0.99,
          decision: 'HANDOFF',
          safetyOverrideApplied: true,
          safetyReason: 'HARD_RULE_PERSONAL_ORDER',
          extractedSlots: {
            category: null,
            maxPriceVnd: null,
            size: null,
            color: null,
            productCode: null
          },
          latencyMs: 14,
          modelVersion: 'fasttext-mock-v1',
          createdAt: '2026-10-26T09:09:51.000Z'
        },
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_2',
        conversationId: 'conv_seed_wait_01',
        seq: 2,
        clientMessageId: null,
        senderType: 'SYSTEM',
        senderName: 'Hệ thống',
        content:
          'Yêu cầu liên quan đến mã đơn hàng cá nhân (#DH102) đã được chuyển ngay sang hàng đợi nhân viên.',
        createdAt: '2026-10-26T09:10:00.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      }
    ],
    conv_seed_closed_02: [
      {
        id: 'msg_seed_3',
        conversationId: 'conv_seed_closed_02',
        seq: 1,
        clientMessageId: 'seed_cli_2',
        senderType: 'CUSTOMER',
        senderName: 'Khách hàng #097',
        content: 'Đơn trên 500k có được freeship không shop?',
        createdAt: '2026-10-26T08:30:00.000Z',
        prediction: {
          id: 'pred_seed_2',
          messageId: 'msg_seed_3',
          intent: 'SHIPPING_POLICY',
          subtopic: 'SHIPPING_FEE',
          confidence: 0.91,
          decision: 'AUTO_REPLY',
          safetyOverrideApplied: false,
          safetyReason: null,
          extractedSlots: {
            category: null,
            maxPriceVnd: 500000,
            size: null,
            color: null,
            productCode: null
          },
          latencyMs: 18,
          modelVersion: 'fasttext-mock-v1',
          createdAt: '2026-10-26T08:30:01.000Z'
        },
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_4',
        conversationId: 'conv_seed_closed_02',
        seq: 2,
        clientMessageId: null,
        senderType: 'BOT',
        senderName: 'Trợ lý AI',
        content:
          '[Phí giao hàng tiêu chuẩn & Miễn phí vận chuyển] Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
        createdAt: '2026-10-26T08:30:02.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_5',
        conversationId: 'conv_seed_closed_02',
        seq: 3,
        clientMessageId: null,
        senderType: 'SYSTEM',
        senderName: 'Hệ thống',
        content: 'Nhân viên Nguyễn Minh Khoa đã đóng hội thoại (Đã hoàn tất tư vấn).',
        createdAt: '2026-10-26T08:40:00.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      }
    ]
  };
}

export function createInitialHandoffEvents(): Record<string, HandoffEventDto[]> {
  return {
    conv_seed_wait_01: [
      {
        id: 'ho_seed_1',
        conversationId: 'conv_seed_wait_01',
        eventType: 'REQUESTED',
        actorType: 'SYSTEM',
        actorId: null,
        actorName: 'Hệ thống Safety Rule',
        reason: 'Phát hiện mã đơn hàng cá nhân (HARD_RULE_PERSONAL_ORDER)',
        createdAt: '2026-10-26T09:10:00.000Z'
      }
    ],
    conv_seed_closed_02: [
      {
        id: 'ho_seed_2',
        conversationId: 'conv_seed_closed_02',
        eventType: 'CLOSED',
        actorType: 'STAFF',
        actorId: 'STAFF_01',
        actorName: 'Nguyễn Minh Khoa',
        reason: 'Đã hoàn tất tư vấn',
        createdAt: '2026-10-26T08:40:00.000Z'
      }
    ]
  };
}

export function createInitialOrders(): OrderDto[] {
  const firstProduct = INITIAL_PRODUCTS[0];
  const firstVariant = firstProduct?.variants?.[0];
  const fourthProduct = INITIAL_PRODUCTS[3];
  const fourthVariant = fourthProduct?.variants?.[0];

  return [
    {
      id: 'ord_seed_101',
      orderCode: 'DH101',
      customerName: 'Trần Minh Quân',
      customerPhone: '0901234567',
      shippingAddress: '125 Nguyễn Huệ, Quận 1, TP.HCM',
      items: [
        {
          productId: firstProduct?.id ?? 'prod_p001',
          productCode: firstProduct?.code ?? 'P001',
          productName: firstProduct?.name ?? 'Áo thun nam Regular Logo',
          variantSku: firstVariant?.sku ?? 'P001-WHT-M',
          color: firstVariant?.color ?? 'Trắng',
          size: firstVariant?.size ?? 'M',
          unitPriceVnd: firstVariant?.priceVnd ?? 249000,
          quantity: 2,
          imageUrl: firstVariant?.imageUrl
        }
      ],
      subtotalVnd: (firstVariant?.priceVnd ?? 249000) * 2,
      shippingFeeVnd: 0,
      totalVnd: (firstVariant?.priceVnd ?? 249000) * 2,
      paymentMethod: 'BANK_QR',
      paymentStatus: 'PAID',
      status: 'SHIPPING',
      createdAt: '2026-11-29T08:30:00.000Z',
      updatedAt: '2026-11-30T10:15:00.000Z'
    },
    {
      id: 'ord_seed_102',
      orderCode: 'DH102',
      customerName: 'Nguyễn Thảo Vy',
      customerPhone: '0987654321',
      shippingAddress: '48 Phố Huế, Hai Bà Trưng, Hà Nội',
      items: [
        {
          productId: fourthProduct?.id ?? 'prod_p004',
          productCode: fourthProduct?.code ?? 'P004',
          productName: fourthProduct?.name ?? 'Áo sơ mi Oxford Classic Fit Essential',
          variantSku: fourthVariant?.sku ?? 'P004-PUR-S',
          color: fourthVariant?.color ?? 'Kẻ tím',
          size: fourthVariant?.size ?? 'S',
          unitPriceVnd: fourthVariant?.priceVnd ?? 399000,
          quantity: 1,
          imageUrl: fourthVariant?.imageUrl
        }
      ],
      subtotalVnd: fourthVariant?.priceVnd ?? 399000,
      shippingFeeVnd: 25000,
      totalVnd: (fourthVariant?.priceVnd ?? 399000) + 25000,
      paymentMethod: 'COD',
      paymentStatus: 'UNPAID',
      status: 'PREPARING',
      createdAt: '2026-11-30T09:00:00.000Z',
      updatedAt: '2026-11-30T09:05:00.000Z'
    }
  ];
}
