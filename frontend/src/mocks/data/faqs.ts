import type { Faq } from '../../api/types';

/** FAQ mẫu cho cửa hàng điện tử */
export const mockFaqs: Faq[] = [
  {
    id: 'faq1',
    question: 'Chính sách đổi trả như thế nào?',
    answer: 'Sản phẩm được đổi trả trong vòng 7 ngày kể từ ngày mua, sản phẩm còn nguyên hộp và phụ kiện.',
    category: 'Chính sách',
    createdAt: '2024-01-01T00:00:00Z',
    updatedAt: '2024-01-01T00:00:00Z',
  },
  {
    id: 'faq2',
    question: 'Thời gian bảo hành là bao lâu?',
    answer: 'Thời gian bảo hành tùy theo sản phẩm, thông thường từ 12 đến 24 tháng. Vui lòng kiểm tra thông tin bảo hành trên trang sản phẩm.',
    category: 'Bảo hành',
    createdAt: '2024-01-02T00:00:00Z',
    updatedAt: '2024-01-02T00:00:00Z',
  },
  {
    id: 'faq3',
    question: 'Giao hàng mất bao lâu?',
    answer: 'Đơn hàng nội thành được giao trong 1-2 ngày làm việc. Đơn hàng ngoại thành từ 3-5 ngày làm việc.',
    category: 'Vận chuyển',
    createdAt: '2024-01-03T00:00:00Z',
    updatedAt: '2024-01-03T00:00:00Z',
  },
  {
    id: 'faq4',
    question: 'Có hỗ trợ trả góp không?',
    answer: 'Cửa hàng hỗ trợ trả góp 0% lãi suất qua thẻ tín dụng của các ngân hàng đối tác cho đơn hàng từ 3 triệu đồng.',
    category: 'Thanh toán',
    createdAt: '2024-01-04T00:00:00Z',
    updatedAt: '2024-01-04T00:00:00Z',
  },
  {
    id: 'faq5',
    question: 'Làm sao để kiểm tra tình trạng đơn hàng?',
    answer: 'Bạn có thể kiểm tra tình trạng đơn hàng bằng cách liên hệ hotline hoặc chat trực tiếp với chúng tôi qua widget chat trên website.',
    category: 'Đơn hàng',
    createdAt: '2024-01-05T00:00:00Z',
    updatedAt: '2024-01-05T00:00:00Z',
  },
  {
    id: 'faq6',
    question: 'Sản phẩm có phải hàng chính hãng không?',
    answer: 'Tất cả sản phẩm tại cửa hàng đều là hàng chính hãng, có tem chống giả và được bảo hành tại các trung tâm bảo hành ủy quyền.',
    category: 'Sản phẩm',
    createdAt: '2024-01-06T00:00:00Z',
    updatedAt: '2024-01-06T00:00:00Z',
  },
];
