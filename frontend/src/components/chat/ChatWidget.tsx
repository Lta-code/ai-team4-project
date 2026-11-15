/**
 * ChatWidget.tsx
 * ---------------
 * Widget chat nổi dành cho khách — entry point của UI chat.
 * Kết hợp useChatWidget hook với UI render.
 *
 * Trạng thái hội thoại hiển thị theo yêu cầu:
 *   BOT_ACTIVE      → không có banner (trạng thái bình thường)
 *   WAITING_AGENT   → banner vàng "Đang chờ nhân viên"
 *   AGENT_ACTIVE    → banner xanh "Nhân viên đang hỗ trợ"
 *   CLOSED          → banner xám "Hội thoại kết thúc"
 */

import { useState, useRef, useEffect } from 'react';
import { useChatWidget } from '../../hooks/useChatWidget';
import WsStatusIndicator from './WsStatusIndicator';
import ConversationStatusBanner from './ConversationStatusBanner';
import type { ClientMessage } from '../../api/types';

function MessageBubble({ msg }: { msg: ClientMessage }) {
  const isGuest = msg.senderType === 'GUEST';
  const isSystem = msg.senderType === 'SYSTEM';

  if (isSystem) {
    return (
      <div className="flex justify-center my-1">
        <span className="text-xs text-gray-400 bg-gray-100 rounded-full px-3 py-1">
          {msg.content}
        </span>
      </div>
    );
  }

  return (
    <div className={`flex ${isGuest ? 'justify-end' : 'justify-start'} mb-2`}>
      <div
        className={`max-w-[80%] rounded-2xl px-3 py-2 text-sm ${
          isGuest
            ? 'bg-blue-500 text-white rounded-br-sm'
            : 'bg-white text-gray-800 border border-gray-200 rounded-bl-sm shadow-sm'
        } ${msg.status === 'SENDING' ? 'opacity-60' : ''} ${
          msg.status === 'FAILED' ? 'border-red-300 bg-red-50 text-red-700' : ''
        }`}
      >
        {msg.content}
        {msg.status === 'FAILED' && (
          <span className="block text-xs mt-0.5 text-red-500">⚠ Gửi thất bại</span>
        )}
      </div>
    </div>
  );
}

export default function ChatWidget() {
  const [isOpen, setIsOpen] = useState(false);
  const [inputValue, setInputValue] = useState('');
  const messagesEndRef = useRef<HTMLDivElement>(null);

  const {
    messages,
    wsStatus,
    conversationStatus,
    isLoading,
    isSending,
    error,
    sendMessage,
    requestHandoff,
    clearError,
  } = useChatWidget();

  // Auto-scroll khi có tin mới
  useEffect(() => {
    if (isOpen) {
      messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages, isOpen]);

  const handleSend = async () => {
    const content = inputValue.trim();
    if (!content || isSending) return;
    setInputValue('');
    await sendMessage(content);
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSend();
    }
  };

  const canHandoff = conversationStatus === 'BOT_ACTIVE' || conversationStatus === 'WAITING_AGENT';
  const isClosed = conversationStatus === 'CLOSED';

  return (
    <>
      {/* FAB Button */}
      <button
        onClick={() => setIsOpen((o) => !o)}
        className="fixed bottom-6 right-6 w-14 h-14 bg-blue-500 hover:bg-blue-600 text-white rounded-full shadow-lg flex items-center justify-center transition-colors z-50"
        aria-label={isOpen ? 'Đóng chat' : 'Mở chat'}
      >
        {isOpen ? (
          <svg className="w-6 h-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
          </svg>
        ) : (
          <svg className="w-6 h-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8 10h.01M12 10h.01M16 10h.01M9 16H5a2 2 0 01-2-2V6a2 2 0 012-2h14a2 2 0 012 2v8a2 2 0 01-2 2h-5l-5 5v-5z" />
          </svg>
        )}
      </button>

      {/* Chat Panel */}
      {isOpen && (
        <div className="fixed bottom-24 right-6 w-80 sm:w-96 h-[500px] bg-white rounded-2xl shadow-2xl flex flex-col z-50 border border-gray-200 overflow-hidden">
          {/* Header */}
          <div className="bg-blue-500 text-white px-4 py-3 flex items-center justify-between">
            <div>
              <h3 className="font-semibold text-sm">TechShop Hỗ trợ</h3>
              <p className="text-xs text-blue-100 mt-0.5">
                {conversationStatus === 'AGENT_ACTIVE' ? 'Nhân viên đang hỗ trợ' : 'Bot hỗ trợ 24/7'}
              </p>
            </div>
            <WsStatusIndicator status={wsStatus} />
          </div>

          {/* Status Banner */}
          <ConversationStatusBanner status={conversationStatus} />

          {/* Error Banner */}
          {error && (
            <div className="bg-red-50 border-b border-red-200 px-3 py-2 flex items-center justify-between">
              <span className="text-xs text-red-700">{error}</span>
              <button onClick={clearError} className="text-red-400 hover:text-red-600 ml-2 text-xs">✕</button>
            </div>
          )}

          {/* Messages */}
          <div className="flex-1 overflow-y-auto px-3 py-3 space-y-1">
            {isLoading ? (
              <div className="flex justify-center items-center h-full text-gray-400 text-sm">
                Đang tải...
              </div>
            ) : messages.length === 0 ? (
              <div className="flex justify-center items-center h-full text-gray-400 text-sm">
                Xin chào! Tôi có thể giúp gì cho bạn?
              </div>
            ) : (
              messages.map((msg) => <MessageBubble key={msg.messageId} msg={msg} />)
            )}
            <div ref={messagesEndRef} />
          </div>

          {/* Input Area */}
          <div className="border-t border-gray-200 p-3">
            {!isClosed ? (
              <div className="flex gap-2">
                <textarea
                  value={inputValue}
                  onChange={(e) => setInputValue(e.target.value)}
                  onKeyDown={handleKeyDown}
                  placeholder="Nhập tin nhắn..."
                  rows={1}
                  className="flex-1 resize-none rounded-xl border border-gray-300 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-transparent"
                  disabled={isSending}
                />
                <button
                  onClick={handleSend}
                  disabled={!inputValue.trim() || isSending}
                  className="bg-blue-500 hover:bg-blue-600 disabled:bg-gray-300 text-white rounded-xl px-3 py-2 transition-colors"
                  aria-label="Gửi"
                >
                  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 19l9 2-9-18-9 18 9-2zm0 0v-8" />
                  </svg>
                </button>
              </div>
            ) : (
              <p className="text-center text-xs text-gray-400">Hội thoại đã kết thúc</p>
            )}

            {/* Handoff button */}
            {canHandoff && (
              <button
                onClick={requestHandoff}
                className="mt-2 w-full text-xs text-blue-500 hover:text-blue-700 hover:underline"
              >
                {conversationStatus === 'WAITING_AGENT' ? '⏳ Đang chờ nhân viên...' : 'Kết nối với nhân viên hỗ trợ'}
              </button>
            )}
          </div>
        </div>
      )}
    </>
  );
}
