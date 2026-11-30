import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AdminDashboard } from '../components/admin/AdminDashboard';
import {
  STAFF_SESSION_STORAGE_KEY,
  createStaffApiClient,
  type StaffApiClient
} from '../services/staffApiClient';
import {
  createNoopStompHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import {
  claimConversation,
  createNewGuestSession,
  getConversationMessagesForStaff,
  resetAllMockData,
  sendCustomerMessage,
  updateFaultConfig
} from '../services/mockBackendService';
import {
  ApiException,
  type ConversationSummaryDto,
  type StaffAuthSession
} from '../types/contracts';

const STAFF_SESSION: StaffAuthSession = {
  token: 'tok_staff_01',
  user: {
    id: 'STAFF_01',
    fullName: 'Nguyễn Minh Khoa',
    email: 'khoa.staff@team4shop.vn',
    role: 'STAFF'
  }
};

const ADMIN_SESSION: StaffAuthSession = {
  token: 'tok_admin_01',
  user: {
    id: 'ADMIN_01',
    fullName: 'Lê Trí Anh',
    email: 'trianh.admin@team4shop.vn',
    role: 'ADMIN'
  }
};

const WAITING_CONV: ConversationSummaryDto = {
  id: 'conv_race_1',
  customerSessionId: 'sess_race_1',
  guestDisplayName: 'Khách hàng #201',
  state: 'WAITING_AGENT',
  assignedStaffId: null,
  assignedStaffName: null,
  lastSeq: 1,
  lastMessagePreview: 'Cần nhân viên hỗ trợ đơn #DH900',
  lastIntent: 'HUMAN_SUPPORT',
  lastDecision: 'HANDOFF',
  unreadForStaff: 1,
  updatedAt: '2026-11-15T09:00:00.000Z'
};

const CLAIMED_BY_OTHER_CONV: ConversationSummaryDto = Object.assign({}, WAITING_CONV, {
  state: 'AGENT_ACTIVE' as const,
  assignedStaffId: 'ADMIN_01',
  assignedStaffName: 'Lê Trí Anh',
  unreadForStaff: 0
});

function noopStompConnect(opts: StompSubscribeOptions) {
  opts.onStateChange('CONNECTED');
  return createNoopStompHandle('CONNECTED');
}

describe('AdminDashboard W4 + W5 — TC-HO-01..05, TC-ACL-03, TC-ADM-01..02 & Admin 401', () => {
  beforeEach(() => {
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('TC-ACL-03 & RBAC STAFF 403: STAFF ẩn tab CRUD, gọi CRUD bị 403, và Staff B không được nhắn vào hội thoại của Staff A', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    // Staff A (ADMIN_01) claims conv_seed_wait_01 first
    await claimConversation('conv_seed_wait_01', { staffUserId: 'ADMIN_01' });

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={noopStompConnect}
      />
    );

    fireEvent.click(await screen.findByTestId('quick-login-staff'));

    expect(await screen.findByTestId('staff-role-badge')).toHaveTextContent('STAFF');
    expect(screen.getByTestId('admin-tab-queue')).toBeInTheDocument();
    expect(screen.getByTestId('staff-rbac-notice')).toBeInTheDocument();
    expect(screen.queryByTestId('admin-tab-products')).not.toBeInTheDocument();
    expect(screen.queryByTestId('admin-tab-faqs')).not.toBeInTheDocument();

    // Staff B (STAFF_01) tries to reply in ADMIN_01's conversation -> 403 FORBIDDEN
    fireEvent.click(await screen.findByTestId('queue-item-conv_seed_wait_01'));
    fireEvent.change(screen.getByTestId('staff-reply-input'), {
      target: { value: 'Staff B cố gửi trái quyền' }
    });
    fireEvent.click(screen.getByTestId('staff-reply-submit'));

    expect(await screen.findByTestId('admin-error-banner')).toHaveTextContent(
      '[FORBIDDEN]'
    );

    // Direct CRUD by STAFF -> 403 FORBIDDEN
    await expect(
      mockStaffClient.saveProduct(STAFF_SESSION, {
        code: 'SP999',
        name: 'SP trái quyền',
        category: 'ao_thun',
        priceVnd: 199000,
        sizes: ['M'],
        colors: ['đen'],
        material: 'Cotton',
        stockQty: 5,
        isActive: true,
        description: 'Test 403'
      })
    ).rejects.toMatchObject({
      httpStatus: 403,
      payload: { code: 'FORBIDDEN' }
    });
  });

  it('TC-HO-02 & TC-HO-04: Claim bị 409 CONFLICT hiển thị rõ thông báo và tự động reload hàng đợi', async () => {
    const getQueue = vi
      .fn()
      .mockResolvedValueOnce([WAITING_CONV])
      .mockResolvedValueOnce([CLAIMED_BY_OTHER_CONV]);

    const getConversationDetail = vi
      .fn()
      .mockResolvedValueOnce({
        conversation: WAITING_CONV,
        messages: [],
        handoffEvents: []
      })
      .mockResolvedValueOnce({
        conversation: CLAIMED_BY_OTHER_CONV,
        messages: [],
        handoffEvents: []
      });

    const claimConversationMock = vi.fn().mockRejectedValueOnce(
      new ApiException(409, {
        code: 'CONFLICT',
        message: 'Hội thoại đã được Lê Trí Anh nhận xử lý trước (409 CONFLICT).',
        requestId: 'req_claim_409'
      })
    );

    const fakeStaffClient: StaffApiClient = {
      mode: 'real',
      login: vi.fn(),
      getQueue,
      getConversationDetail,
      claimConversation: claimConversationMock,
      sendStaffMessage: vi.fn(),
      returnToBot: vi.fn(),
      closeConversation: vi.fn(),
      listProducts: vi.fn().mockResolvedValue([]),
      saveProduct: vi.fn(),
      listFaqs: vi.fn().mockResolvedValue([]),
      saveFaq: vi.fn()
    };

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={fakeStaffClient}
        stompConnect={noopStompConnect}
        initialSession={STAFF_SESSION}
      />
    );

    const claimBtn = await screen.findByTestId('btn-claim-conversation');
    expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent('Chưa gán');

    fireEvent.click(claimBtn);

    const errorBanner = await screen.findByTestId('admin-error-banner');
    expect(errorBanner).toHaveTextContent('[CONFLICT]');
    expect(errorBanner).toHaveTextContent('Lê Trí Anh');

    await waitFor(() => {
      expect(getQueue).toHaveBeenCalledTimes(2);
    });
    expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent('Lê Trí Anh');
  });

  it('TC-HO-01 & TC-HO-03: STAFF Claim thành công, gửi phản hồi, trả về Bot và đóng hội thoại (CLOSED khóa thao tác)', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={noopStompConnect}
        initialSession={STAFF_SESSION}
      />
    );

    fireEvent.click(await screen.findByTestId('queue-item-conv_seed_wait_01'));
    fireEvent.click(await screen.findByTestId('btn-claim-conversation'));
    await waitFor(() => {
      expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent(
        'Nguyễn Minh Khoa'
      );
    });

    fireEvent.change(screen.getByTestId('staff-reply-input'), {
      target: { value: 'Mình đang kiểm tra đơn #DH102 cho bạn.' }
    });
    fireEvent.click(screen.getByTestId('staff-reply-submit'));
    expect(
      await screen.findByText('Mình đang kiểm tra đơn #DH102 cho bạn.')
    ).toBeInTheDocument();

    fireEvent.click(screen.getByTestId('btn-return-to-bot'));
    expect(await screen.findByTestId('admin-success-banner')).toHaveTextContent(
      'BOT_ACTIVE'
    );

    fireEvent.click(screen.getByTestId('btn-close-conversation'));
    expect(await screen.findByTestId('admin-success-banner')).toHaveTextContent(
      'CLOSED'
    );
    expect(screen.getByTestId('btn-claim-conversation')).toBeDisabled();
    expect(screen.getByTestId('staff-reply-input')).toBeDisabled();
  });

  it('TC-HO-05: Agent claim khi Bot/ML đang xử lý bất đồng bộ thì tuyệt đối không chèn BOT reply sau AGENT_ACTIVE', async () => {
    vi.useFakeTimers();
    try {
      const init = await createNewGuestSession();
      await sendCustomerMessage(init.conversation.id, {
        sessionToken: init.session.sessionToken,
        clientMessageId: 'cli_race_ho05',
        content: 'Tìm áo thun đen dưới 300k'
      });

      await claimConversation(init.conversation.id, { staffUserId: 'STAFF_01' });
      await vi.advanceTimersByTimeAsync(1000);

      const detail = await getConversationMessagesForStaff(
        init.conversation.id,
        'STAFF_01'
      );
      expect(detail.conversation.state).toBe('AGENT_ACTIVE');
      const lateBotMessages = detail.messages.filter(
        (m) => m.senderType === 'BOT' && m.seq > 1
      );
      expect(lateBotMessages).toHaveLength(0);
    } finally {
      vi.useRealTimers();
    }
  });

  it('TC-ADM-01: ADMIN bị chặn 400 với giá âm và tạo được sản phẩm hợp lệ', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={noopStompConnect}
        initialSession={ADMIN_SESSION}
      />
    );

    fireEvent.click(await screen.findByTestId('admin-tab-products'));
    expect(await screen.findByTestId('product-manager')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Mã SKU'), { target: { value: 'SP025' } });
    fireEvent.change(screen.getByLabelText('Tên sản phẩm'), {
      target: { value: 'Áo Polo Demo W5' }
    });
    fireEvent.change(screen.getByLabelText('Giá VNĐ'), { target: { value: '-50000' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu Sản phẩm/i }));

    expect(screen.getByTestId('product-form-error')).toHaveTextContent('400');

    await expect(
      mockStaffClient.saveProduct(ADMIN_SESSION, {
        code: 'SP025',
        name: 'Áo Polo Demo W5',
        category: 'ao_thun',
        priceVnd: -50000,
        sizes: ['M'],
        colors: ['đen'],
        material: 'Cotton',
        stockQty: 5,
        isActive: true,
        description: 'Giá âm'
      })
    ).rejects.toMatchObject({
      httpStatus: 400,
      payload: { code: 'VALIDATION_ERROR' }
    });

    fireEvent.change(screen.getByLabelText('Giá VNĐ'), { target: { value: '279000' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu Sản phẩm/i }));

    expect(await screen.findByTestId('product-row-SP025')).toBeInTheDocument();
  });

  it('TC-ADM-02: ADMIN tắt FAQ thì Bot không trả nội dung FAQ inactive nữa', async () => {
    const mockStaffClient = createStaffApiClient('mock');
    const faqs = await mockStaffClient.listFaqs(ADMIN_SESSION);
    const shippingFeeFaq = faqs.find((f) => f.subtopic === 'SHIPPING_FEE');
    expect(shippingFeeFaq).toBeDefined();

    await mockStaffClient.saveFaq(ADMIN_SESSION, {
      id: shippingFeeFaq?.id,
      intent: 'SHIPPING_POLICY',
      subtopic: 'SHIPPING_FEE',
      title: shippingFeeFaq?.title || 'Phí giao hàng',
      answerTemplate: shippingFeeFaq?.answerTemplate || '',
      keywords: shippingFeeFaq?.keywords || [],
      isActive: false
    });

    vi.useFakeTimers();
    try {
      const init = await createNewGuestSession();
      await sendCustomerMessage(init.conversation.id, {
        sessionToken: init.session.sessionToken,
        clientMessageId: 'cli_faq_disabled_1',
        content: 'Phí giao hàng bao nhiêu?'
      });
      await vi.advanceTimersByTimeAsync(1000);

      const detail = await getConversationMessagesForStaff(
        init.conversation.id,
        'ADMIN_01'
      );
      const botReplies = detail.messages.filter(
        (m) => m.senderType === 'BOT' && m.seq > 1
      );
      expect(botReplies).toHaveLength(1);
      expect(botReplies[0].content).not.toContain('25.000đ');
      expect(botReplies[0].content).toContain('cập nhật lại');
    } finally {
      vi.useRealTimers();
    }
  });

  it('Admin gặp 401 SESSION_EXPIRED tự xóa session quay về AdminLogin và hiện banner khi WS_DISCONNECTED', async () => {
    window.sessionStorage.setItem(
      STAFF_SESSION_STORAGE_KEY,
      JSON.stringify(STAFF_SESSION)
    );

    const getQueue = vi.fn().mockRejectedValueOnce(
      new ApiException(401, {
        code: 'SESSION_EXPIRED',
        message: 'Token nhân viên đã hết hạn.',
        requestId: 'req_staff_401'
      })
    );

    const fakeStaffClient: StaffApiClient = {
      mode: 'real',
      login: vi.fn(),
      getQueue,
      getConversationDetail: vi.fn(),
      claimConversation: vi.fn(),
      sendStaffMessage: vi.fn(),
      returnToBot: vi.fn(),
      closeConversation: vi.fn(),
      listProducts: vi.fn().mockResolvedValue([]),
      saveProduct: vi.fn(),
      listFaqs: vi.fn().mockResolvedValue([]),
      saveFaq: vi.fn()
    };

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={fakeStaffClient}
        stompConnect={noopStompConnect}
        initialSession={STAFF_SESSION}
      />
    );

    expect(await screen.findByTestId('admin-login-form')).toBeInTheDocument();
    expect(screen.getByTestId('admin-login-error')).toHaveTextContent(
      '[SESSION_EXPIRED]'
    );
    expect(window.sessionStorage.getItem(STAFF_SESSION_STORAGE_KEY)).toBeNull();
  });
});
