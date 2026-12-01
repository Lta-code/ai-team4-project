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
    sku: 'SP001',
    name: 'Áo Thun Cotton Basic Cổ Tròn',
    category: 'ao_thun',
    priceVnd: 199000,
    price: 199000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'xám'],
    material: '100% Cotton Compact 220gsm thấm hút mồ hôi',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['đen', 'trắng', 'xám'],
      material: '100% Cotton Compact 220gsm thấm hút mồ hôi',
      description: 'Form regular dễ phối đồ hằng ngày, không xù lông sau khi giặt máy.'
    },
    stockQty: 24,
    isActive: true,
    description: 'Form regular dễ phối đồ hằng ngày, không xù lông sau khi giặt máy.'
  },
  {
    id: 'prod_02',
    code: 'SP002',
    sku: 'SP002',
    name: 'Áo Thun Boxy Oversize Heavy',
    category: 'ao_thun',
    priceVnd: 259000,
    price: 259000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Cotton 260gsm dày dặn đứng form',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đen', 'be', 'xanh navy'],
      material: 'Cotton 260gsm dày dặn đứng form',
      description: 'Dáng boxy trẻ trung, cổ bo dày 2.5cm hạn chế giãn.'
    },
    stockQty: 15,
    isActive: true,
    description: 'Dáng boxy trẻ trung, cổ bo dày 2.5cm hạn chế giãn.'
  },
  {
    id: 'prod_03',
    code: 'SP003',
    sku: 'SP003',
    name: 'Áo Thun Polo Pique Phối Bo',
    category: 'ao_thun',
    priceVnd: 329000,
    price: 329000,
    sizes: ['S', 'M', 'L', 'XL', 'XXL'],
    colors: ['trắng', 'xanh rêu', 'đen'],
    material: 'Vải cá sấu Cotton Pique thoáng khí',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL', 'XXL'],
      colors: ['trắng', 'xanh rêu', 'đen'],
      material: 'Vải cá sấu Cotton Pique thoáng khí',
      description: 'Phù hợp đi làm và đi chơi, khuy cúc khắc logo bền màu.'
    },
    stockQty: 18,
    isActive: true,
    description: 'Phù hợp đi làm và đi chơi, khuy cúc khắc logo bền màu.'
  },
  {
    id: 'prod_04',
    code: 'SP004',
    sku: 'SP004',
    name: 'Áo Sơ Mi Oxford Tay Dài',
    category: 'so_mi',
    priceVnd: 369000,
    price: 369000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['trắng', 'xanh dương', 'be'],
    material: 'Cotton Oxford chống nhăn nhẹ',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['trắng', 'xanh dương', 'be'],
      material: 'Cotton Oxford chống nhăn nhẹ',
      description: 'Form slim-regular lịch sự, dễ ủi phẳng.'
    },
    stockQty: 14,
    isActive: true,
    description: 'Form slim-regular lịch sự, dễ ủi phẳng.'
  },
  {
    id: 'prod_05',
    code: 'SP005',
    sku: 'SP005',
    name: 'Áo Sơ Mi Đũi Cổ Tàu Mát Mẻ',
    category: 'so_mi',
    priceVnd: 289000,
    price: 289000,
    sizes: ['M', 'L', 'XL'],
    colors: ['trắng', 'be', 'xám'],
    material: 'Linen pha Cotton mềm nhẹ',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['trắng', 'be', 'xám'],
      material: 'Linen pha Cotton mềm nhẹ',
      description: 'Thoáng mát cho thời tiết nắng nóng, phù hợp dạo phố.'
    },
    stockQty: 9,
    isActive: true,
    description: 'Thoáng mát cho thời tiết nắng nóng, phù hợp dạo phố.'
  },
  {
    id: 'prod_06',
    code: 'SP006',
    sku: 'SP006',
    name: 'Quần Jeans Slimfit Co Giãn',
    category: 'quan_jeans',
    priceVnd: 449000,
    price: 449000,
    sizes: ['28', '29', '30', '31', '32', '34'],
    colors: ['xanh dương', 'đen', 'xám'],
    material: 'Denim 98% Cotton + 2% Spandex co giãn 2 chiều',
    attributes: {
      sizes: ['28', '29', '30', '31', '32', '34'],
      colors: ['xanh dương', 'đen', 'xám'],
      material: 'Denim 98% Cotton + 2% Spandex co giãn 2 chiều',
      description: 'Ống ôm vừa phải, tôn dáng nhưng vẫn thoải mái vận động.'
    },
    stockQty: 20,
    isActive: true,
    description: 'Ống ôm vừa phải, tôn dáng nhưng vẫn thoải mái vận động.'
  },
  {
    id: 'prod_07',
    code: 'SP007',
    sku: 'SP007',
    name: 'Quần Jeans Ống Suông Straight',
    category: 'quan_jeans',
    priceVnd: 489000,
    price: 489000,
    sizes: ['29', '30', '31', '32'],
    colors: ['xanh navy', 'xanh dương', 'đen'],
    material: '100% Cotton Denim wash vintage 12oz',
    attributes: {
      sizes: ['29', '30', '31', '32'],
      colors: ['xanh navy', 'xanh dương', 'đen'],
      material: '100% Cotton Denim wash vintage 12oz',
      description: 'Form suông che khuyết điểm chân, độ bền màu cao.'
    },
    stockQty: 11,
    isActive: true,
    description: 'Form suông che khuyết điểm chân, độ bền màu cao.'
  },
  {
    id: 'prod_08',
    code: 'SP008',
    sku: 'SP008',
    name: 'Áo Khoác Dù Windbreaker 2 Lớp',
    category: 'ao_khoac',
    priceVnd: 499000,
    price: 499000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'xanh rêu', 'xám'],
    material: 'Nylon trượt nước nhẹ + Lót lưới thoáng khí',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đen', 'xanh rêu', 'xám'],
      material: 'Nylon trượt nước nhẹ + Lót lưới thoáng khí',
      description: 'Chống gió, chống nắng UPF40+, có túi khóa kéo trong tiện lợi.'
    },
    stockQty: 12,
    isActive: true,
    description: 'Chống gió, chống nắng UPF40+, có túi khóa kéo trong tiện lợi.'
  },
  {
    id: 'prod_09',
    code: 'SP009',
    sku: 'SP009',
    name: 'Áo Khoác Hoodie Nỉ Bông Zip',
    category: 'ao_khoac',
    priceVnd: 549000,
    price: 549000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['xám', 'đen', 'đỏ đô'],
    material: 'Nỉ Cotton 380gsm giữ ấm tốt',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['xám', 'đen', 'đỏ đô'],
      material: 'Nỉ Cotton 380gsm giữ ấm tốt',
      description: 'Khóa kéo YKK mượt mà, nón 2 lớp đứng dáng.'
    },
    stockQty: 7,
    isActive: true,
    description: 'Khóa kéo YKK mượt mà, nón 2 lớp đứng dáng.'
  },
  {
    id: 'prod_010',
    code: 'SP010',
    sku: 'SP010',
    name: 'Nón Lưỡi Trai Kaki Thêu Chữ',
    category: 'phu_kien',
    priceVnd: 139000,
    price: 139000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Kaki Cotton 100% có khóa điều chỉnh vòng đầu',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['đen', 'be', 'xanh navy'],
      material: 'Kaki Cotton 100% có khóa điều chỉnh vòng đầu',
      description: 'Phù hợp vòng đầu 54-60cm, giữ form vành nón tốt.'
    },
    stockQty: 30,
    isActive: true,
    description: 'Phù hợp vòng đầu 54-60cm, giữ form vành nón tốt.'
  },
  {
    id: 'prod_011',
    code: 'SP011',
    sku: 'SP011',
    name: 'Túi Tote Canvas Chống Thấm Nhẹ',
    category: 'phu_kien',
    priceVnd: 179000,
    price: 179000,
    sizes: ['FREESIZE'],
    colors: ['be', 'đen'],
    material: 'Vải bố Canvas 14oz dày, có khóa miệng túi',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['be', 'đen'],
      material: 'Vải bố Canvas 14oz dày, có khóa miệng túi',
      description: 'Đựng vừa laptop 15.6 inch và tài liệu A4.'
    },
    stockQty: 22,
    isActive: true,
    description: 'Đựng vừa laptop 15.6 inch và tài liệu A4.'
  },
  {
    id: 'prod_012',
    code: 'SP012',
    sku: 'SP012',
    name: 'Áo Thun Thể Thao DryFit (Mẫu Cũ)',
    category: 'ao_thun',
    priceVnd: 159000,
    price: 159000,
    sizes: ['M', 'L'],
    colors: ['xanh dương', 'đen'],
    material: 'Polyester thoáng khí nhanh khô',
    attributes: {
      sizes: ['M', 'L'],
      colors: ['xanh dương', 'đen'],
      material: 'Polyester thoáng khí nhanh khô',
      description: 'Sản phẩm ngừng kinh doanh tạm thời để kiểm chứng bộ lọc isActive.'
    },
    stockQty: 0,
    isActive: false,
    description: 'Sản phẩm ngừng kinh doanh tạm thời để kiểm chứng bộ lọc isActive.'
  },
  {
    id: 'prod_013',
    code: 'SP013',
    sku: 'SP013',
    name: 'Áo Thun Raglan Phối Tay Thể Thao',
    category: 'ao_thun',
    priceVnd: 229000,
    price: 229000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['trắng', 'xanh navy', 'xám'],
    material: 'Cotton 230gsm co giãn 4 chiều mềm mịn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['trắng', 'xanh navy', 'xám'],
      material: 'Cotton 230gsm co giãn 4 chiều mềm mịn',
      description: 'Tay raglan phối màu năng động, dễ vận động hằng ngày.'
    },
    stockQty: 19,
    isActive: true,
    description: 'Tay raglan phối màu năng động, dễ vận động hằng ngày.'
  },
  {
    id: 'prod_014',
    code: 'SP014',
    sku: 'SP014',
    name: 'Áo Thun Cổ Tim Slimfit Mềm Mịn',
    category: 'ao_thun',
    priceVnd: 219000,
    price: 219000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'nâu'],
    material: 'Cotton pha Modal mát mịn thân thiện da',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['đen', 'trắng', 'nâu'],
      material: 'Cotton pha Modal mát mịn thân thiện da',
      description: 'Dáng ôm gọn tôn vai, mặc lót blazer hoặc mặc rời đều đẹp.'
    },
    stockQty: 16,
    isActive: true,
    description: 'Dáng ôm gọn tôn vai, mặc lót blazer hoặc mặc rời đều đẹp.'
  },
  {
    id: 'prod_015',
    code: 'SP015',
    sku: 'SP015',
    name: 'Áo Sơ Mi Flannel Kẻ Caro Cổ Điển',
    category: 'so_mi',
    priceVnd: 349000,
    price: 349000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đỏ đô', 'xanh navy', 'xám'],
    material: 'Cotton Flannel chải bông nhẹ giữ form',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đỏ đô', 'xanh navy', 'xám'],
      material: 'Cotton Flannel chải bông nhẹ giữ form',
      description: 'Có thể mặc cài nút hoặc khoác ngoài áo thun basic.'
    },
    stockQty: 13,
    isActive: true,
    description: 'Có thể mặc cài nút hoặc khoác ngoài áo thun basic.'
  },
  {
    id: 'prod_016',
    code: 'SP016',
    sku: 'SP016',
    name: 'Áo Sơ Mi Cuban Cổ Vest Tay Ngắn',
    category: 'so_mi',
    priceVnd: 319000,
    price: 319000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['be', 'đen', 'xanh rêu'],
    material: 'Rayon pha Linen rũ nhẹ ít nhăn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['be', 'đen', 'xanh rêu'],
      material: 'Rayon pha Linen rũ nhẹ ít nhăn',
      description: 'Cổ mở phóng khoáng phù hợp đi biển và dạo phố cuối tuần.'
    },
    stockQty: 17,
    isActive: true,
    description: 'Cổ mở phóng khoáng phù hợp đi biển và dạo phố cuối tuần.'
  },
  {
    id: 'prod_017',
    code: 'SP017',
    sku: 'SP017',
    name: 'Áo Sơ Mi Poplin Công Sở Chống Nhăn',
    category: 'so_mi',
    priceVnd: 399000,
    price: 399000,
    sizes: ['S', 'M', 'L', 'XL', 'XXL'],
    colors: ['trắng', 'xanh dương'],
    material: 'Cotton Poplin 2 lớp xử lý hạn chế nhăn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL', 'XXL'],
      colors: ['trắng', 'xanh dương'],
      material: 'Cotton Poplin 2 lớp xử lý hạn chế nhăn',
      description: 'Bề mặt vải mịn phẳng, giữ nếp cổ áo suốt ngày dài làm việc.'
    },
    stockQty: 10,
    isActive: true,
    description: 'Bề mặt vải mịn phẳng, giữ nếp cổ áo suốt ngày dài làm việc.'
  },
  {
    id: 'prod_018',
    code: 'SP018',
    sku: 'SP018',
    name: 'Quần Jeans Baggy Ống Rộng Vintage',
    category: 'quan_jeans',
    priceVnd: 519000,
    price: 519000,
    sizes: ['28', '29', '30', '31', '32'],
    colors: ['xanh dương', 'xám', 'đen'],
    material: '100% Cotton Denim 13oz wash nhẹ',
    attributes: {
      sizes: ['28', '29', '30', '31', '32'],
      colors: ['xanh dương', 'xám', 'đen'],
      material: '100% Cotton Denim 13oz wash nhẹ',
      description: 'Form baggy rộng thoải mái, chuẩn phong cách streetwear.'
    },
    stockQty: 14,
    isActive: true,
    description: 'Form baggy rộng thoải mái, chuẩn phong cách streetwear.'
  },
  {
    id: 'prod_019',
    code: 'SP019',
    sku: 'SP019',
    name: 'Quần Jeans Tapered Wash Xám Khói',
    category: 'quan_jeans',
    priceVnd: 469000,
    price: 469000,
    sizes: ['29', '30', '31', '32', '34'],
    colors: ['xám', 'đen'],
    material: 'Denim 99% Cotton + 1% Elastane đứng dáng',
    attributes: {
      sizes: ['29', '30', '31', '32', '34'],
      colors: ['xám', 'đen'],
      material: 'Denim 99% Cotton + 1% Elastane đứng dáng',
      description: 'Đùi thoải mái và thu gọn dần xuống cổ chân, dễ phối sneaker.'
    },
    stockQty: 8,
    isActive: true,
    description: 'Đùi thoải mái và thu gọn dần xuống cổ chân, dễ phối sneaker.'
  },
  {
    id: 'prod_020',
    code: 'SP020',
    sku: 'SP020',
    name: 'Quần Jeans Cargo Túi Hộp Cá Tính',
    category: 'quan_jeans',
    priceVnd: 529000,
    price: 529000,
    sizes: ['29', '30', '31', '32'],
    colors: ['đen', 'xanh rêu', 'xám'],
    material: 'Denim Twill dày dặn bền màu',
    attributes: {
      sizes: ['29', '30', '31', '32'],
      colors: ['đen', 'xanh rêu', 'xám'],
      material: 'Denim Twill dày dặn bền màu',
      description: 'Thiết kế 6 túi hộp tiện lợi, hiện tạm hết hàng chờ nhập đợt mới.'
    },
    stockQty: 0,
    isActive: true,
    description: 'Thiết kế 6 túi hộp tiện lợi, hiện tạm hết hàng chờ nhập đợt mới.'
  },
  {
    id: 'prod_021',
    code: 'SP021',
    sku: 'SP021',
    name: 'Áo Khoác Bomber Kaki Lót Lụa',
    category: 'ao_khoac',
    priceVnd: 589000,
    price: 589000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'xanh rêu', 'be'],
    material: 'Kaki Cotton 2 lớp lót lụa mềm mịn',
    attributes: {
      sizes: ['M', 'L', 'XL'],
      colors: ['đen', 'xanh rêu', 'be'],
      material: 'Kaki Cotton 2 lớp lót lụa mềm mịn',
      description: 'Bo cổ tay dày dặn, khóa kéo kim loại chắc chắn, có túi trong.'
    },
    stockQty: 9,
    isActive: true,
    description: 'Bo cổ tay dày dặn, khóa kéo kim loại chắc chắn, có túi trong.'
  },
  {
    id: 'prod_022',
    code: 'SP022',
    sku: 'SP022',
    name: 'Áo Khoác Denim Trucker Wash Nhẹ',
    category: 'ao_khoac',
    priceVnd: 629000,
    price: 629000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['xanh dương', 'đen'],
    material: '100% Cotton Denim 13.5oz chắc chắn',
    attributes: {
      sizes: ['S', 'M', 'L', 'XL'],
      colors: ['xanh dương', 'đen'],
      material: '100% Cotton Denim 13.5oz chắc chắn',
      description: 'Form trucker cổ điển với 2 túi ngực nút đồng bền bỉ.'
    },
    stockQty: 6,
    isActive: true,
    description: 'Form trucker cổ điển với 2 túi ngực nút đồng bền bỉ.'
  },
  {
    id: 'prod_023',
    code: 'SP023',
    sku: 'SP023',
    name: 'Thắt Lưng Da Bò Khóa Kim Cổ Điển',
    category: 'phu_kien',
    priceVnd: 249000,
    price: 249000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'nâu'],
    material: 'Da bò nguyên tấm bản 3.2cm + Khóa hợp kim mờ',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['đen', 'nâu'],
      material: 'Da bò nguyên tấm bản 3.2cm + Khóa hợp kim mờ',
      description: 'Dễ cắt chỉnh chiều dài theo vòng eo, phù hợp quần jeans và quần tây.'
    },
    stockQty: 25,
    isActive: true,
    description: 'Dễ cắt chỉnh chiều dài theo vòng eo, phù hợp quần jeans và quần tây.'
  },
  {
    id: 'prod_024',
    code: 'SP024',
    sku: 'SP024',
    name: 'Balo Laptop Chống Nước 15.6 Inch',
    category: 'phu_kien',
    priceVnd: 429000,
    price: 429000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'xám', 'xanh navy'],
    material: 'Vải Oxford trượt nước + Đệm chống sốc 3 lớp',
    attributes: {
      sizes: ['FREESIZE'],
      colors: ['đen', 'xám', 'xanh navy'],
      material: 'Vải Oxford trượt nước + Đệm chống sốc 3 lớp',
      description: 'Ngăn riêng laptop 15.6 inch, quai đeo trợ lực thoáng lưng.'
    },
    stockQty: 11,
    isActive: true,
    description: 'Ngăn riêng laptop 15.6 inch, quai đeo trợ lực thoáng lưng.'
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
