import type {
  ConversationSummaryDto,
  FaqDto,
  HandoffEventDto,
  MessageDto,
  ProductDto,
  StaffUserDto
} from '../types/contracts';

export const INITIAL_PRODUCTS: ProductDto[] = [
  {
    id: 'prod_01',
    code: 'SP001',
    name: 'Áo Thun Cotton Basic Cổ Tròn',
    category: 'ao_thun',
    priceVnd: 199000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'xám'],
    material: '100% Cotton Compact 220gsm thấm hút mồ hôi',
    stockQty: 24,
    isActive: true,
    description: 'Form regular dễ phối đồ hằng ngày, không xù lông sau khi giặt máy.'
  },
  {
    id: 'prod_02',
    code: 'SP002',
    name: 'Áo Thun Boxy Oversize Heavy',
    category: 'ao_thun',
    priceVnd: 259000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Cotton 260gsm dày dặn đứng form',
    stockQty: 15,
    isActive: true,
    description: 'Dáng boxy trẻ trung, cổ bo dày 2.5cm hạn chế giãn.'
  },
  {
    id: 'prod_03',
    code: 'SP003',
    name: 'Áo Thun Polo Pique Phối Bo',
    category: 'ao_thun',
    priceVnd: 329000,
    sizes: ['S', 'M', 'L', 'XL', 'XXL'],
    colors: ['trắng', 'xanh rêu', 'đen'],
    material: 'Vải cá sấu Cotton Pique thoáng khí',
    stockQty: 18,
    isActive: true,
    description: 'Phù hợp đi làm và đi chơi, khuy cúc khắc logo bền màu.'
  },
  {
    id: 'prod_04',
    code: 'SP004',
    name: 'Áo Sơ Mi Oxford Tay Dài',
    category: 'so_mi',
    priceVnd: 369000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['trắng', 'xanh dương', 'be'],
    material: 'Cotton Oxford chống nhăn nhẹ',
    stockQty: 14,
    isActive: true,
    description: 'Form slim-regular lịch sự, dễ ủi phẳng.'
  },
  {
    id: 'prod_05',
    code: 'SP005',
    name: 'Áo Sơ Mi Đũi Cổ Tàu Mát Mẻ',
    category: 'so_mi',
    priceVnd: 289000,
    sizes: ['M', 'L', 'XL'],
    colors: ['trắng', 'be', 'xám'],
    material: 'Linen pha Cotton mềm nhẹ',
    stockQty: 9,
    isActive: true,
    description: 'Thoáng mát cho thời tiết nắng nóng, phù hợp dạo phố.'
  },
  {
    id: 'prod_06',
    code: 'SP006',
    name: 'Quần Jeans Slimfit Co Giãn',
    category: 'quan_jeans',
    priceVnd: 449000,
    sizes: ['28', '29', '30', '31', '32', '34'],
    colors: ['xanh dương', 'đen', 'xám'],
    material: 'Denim 98% Cotton + 2% Spandex co giãn 2 chiều',
    stockQty: 20,
    isActive: true,
    description: 'Ống ôm vừa phải, tôn dáng nhưng vẫn thoải mái vận động.'
  },
  {
    id: 'prod_07',
    code: 'SP007',
    name: 'Quần Jeans Ống Suông Straight',
    category: 'quan_jeans',
    priceVnd: 489000,
    sizes: ['29', '30', '31', '32'],
    colors: ['xanh navy', 'xanh dương', 'đen'],
    material: '100% Cotton Denim wash vintage 12oz',
    stockQty: 11,
    isActive: true,
    description: 'Form suông che khuyết điểm chân, độ bền màu cao.'
  },
  {
    id: 'prod_08',
    code: 'SP008',
    name: 'Áo Khoác Dù Windbreaker 2 Lớp',
    category: 'ao_khoac',
    priceVnd: 499000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'xanh rêu', 'xám'],
    material: 'Nylon trượt nước nhẹ + Lót lưới thoáng khí',
    stockQty: 12,
    isActive: true,
    description: 'Chống gió, chống nắng UPF40+, có túi khóa kéo trong tiện lợi.'
  },
  {
    id: 'prod_09',
    code: 'SP009',
    name: 'Áo Khoác Hoodie Nỉ Bông Zip',
    category: 'ao_khoac',
    priceVnd: 549000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['xám', 'đen', 'đỏ đô'],
    material: 'Nỉ Cotton 380gsm giữ ấm tốt',
    stockQty: 7,
    isActive: true,
    description: 'Khóa kéo YKK mượt mà, nón 2 lớp đứng dáng.'
  },
  {
    id: 'prod_010',
    code: 'SP010',
    name: 'Nón Lưỡi Trai Kaki Thêu Chữ',
    category: 'phu_kien',
    priceVnd: 139000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Kaki Cotton 100% có khóa điều chỉnh vòng đầu',
    stockQty: 30,
    isActive: true,
    description: 'Phù hợp vòng đầu 54-60cm, giữ form vành nón tốt.'
  },
  {
    id: 'prod_011',
    code: 'SP011',
    name: 'Túi Tote Canvas Chống Thấm Nhẹ',
    category: 'phu_kien',
    priceVnd: 179000,
    sizes: ['FREESIZE'],
    colors: ['be', 'đen'],
    material: 'Vải bố Canvas 14oz dày, có khóa miệng túi',
    stockQty: 22,
    isActive: true,
    description: 'Đựng vừa laptop 15.6 inch và tài liệu A4.'
  },
  {
    id: 'prod_012',
    code: 'SP012',
    name: 'Áo Thun Thể Thao DryFit (Mẫu Cũ)',
    category: 'ao_thun',
    priceVnd: 159000,
    sizes: ['M', 'L'],
    colors: ['xanh dương', 'đen'],
    material: 'Polyester thoáng khí nhanh khô',
    stockQty: 0,
    isActive: false,
    description: 'Sản phẩm ngừng kinh doanh tạm thời để kiểm chứng bộ lọc isActive.'
  }
];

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
          'Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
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
