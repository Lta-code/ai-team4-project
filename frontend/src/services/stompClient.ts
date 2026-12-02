import { Client, Versions, type IMessage } from '@stomp/stompjs';
import type {
  ConversationState,
  RestMessageDto,
  WsConnectionState
} from '../types/contracts';
import { type ApiMode, getApiMode, toRestMessage } from './chatApiClient';
import { subscribeRealtime } from './mockBackendService';

export interface StompChatEvent {
  type: 'MESSAGE_CREATED' | 'CONVERSATION_UPDATED' | 'STORE_RESET';
  conversationId?: string;
  status?: ConversationState;
  message?: RestMessageDto;
}

export interface StompSubscribeOptions {
  mode?: ApiMode;
  role: 'GUEST' | 'STAFF';
  token: string;
  conversationId?: string;
  brokerUrl?: string;
  destination?: string;
  onEvent: (event: StompChatEvent) => void;
  onStateChange: (state: WsConnectionState, reason?: string) => void;
  onReconnected?: () => void;
  isMockDisconnected?: () => boolean;
  baseBackoffMs?: number;
  maxBackoffMs?: number;
}

export interface StompConnectionHandle {
  disconnect(): void;
  getState(): WsConnectionState;
  setSimulatedDisconnected?(disconnected: boolean): void;
}

const VALID_STATES: readonly ConversationState[] = [
  'BOT_ACTIVE',
  'WAITING_AGENT',
  'AGENT_ACTIVE',
  'CLOSED'
];

function isConversationState(value: unknown): value is ConversationState {
  return (
    typeof value === 'string' &&
    VALID_STATES.includes(value as ConversationState)
  );
}

export function computeReconnectBackoffMs(
  attempt: number,
  baseMs = 1000,
  maxMs = 15000
): number {
  const safeAttempt = Math.max(0, Math.floor(attempt));
  const raw = baseMs * Math.pow(2, safeAttempt);
  return Math.min(maxMs, raw);
}

export function resolveWsBrokerUrl(override?: string): string {
  const raw = (
    override ||
    import.meta.env.VITE_WS_ENDPOINT ||
    '/ws/chat'
  ).trim();
  if (/^wss?:\/\//i.test(raw)) {
    return raw;
  }
  if (/^https?:\/\//i.test(raw)) {
    return raw.replace(/^http/i, 'ws');
  }
  const normalizedPath = raw.startsWith('/') ? raw : `/${raw}`;
  if (typeof window !== 'undefined' && window.location && window.location.host) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${protocol}//${window.location.host}${normalizedPath}`;
  }
  return `ws://127.0.0.1:5173${normalizedPath}`;
}

export function resolveStompDestination(
  role: 'GUEST' | 'STAFF',
  conversationId?: string,
  override?: string
): string {
  const envDefault =
    role === 'GUEST'
      ? import.meta.env.VITE_WS_GUEST_DESTINATION || '/user/queue/chat'
      : import.meta.env.VITE_WS_STAFF_DESTINATION || '/user/queue/staff';
  const template = (override || envDefault).trim();
  if (conversationId && template.includes('{conversationId}')) {
    return template.replace('{conversationId}', encodeURIComponent(conversationId));
  }
  return template;
}

function parseRestMessageFromObj(
  obj: Record<string, unknown>,
  fallbackConversationId?: string
): RestMessageDto | undefined {
  const messageId =
    typeof obj.messageId === 'string'
      ? obj.messageId
      : typeof obj.id === 'string'
        ? obj.id
        : '';
  const seq =
    typeof obj.sequenceNo === 'number'
      ? obj.sequenceNo
      : typeof obj.seq === 'number'
        ? obj.seq
        : NaN;
  const senderType = obj.senderType;

  if (
    messageId.length === 0 ||
    !Number.isFinite(seq) ||
    (senderType !== 'CUSTOMER' &&
      senderType !== 'BOT' &&
      senderType !== 'STAFF' &&
      senderType !== 'SYSTEM')
  ) {
    return undefined;
  }

  return {
    messageId,
    conversationId:
      typeof obj.conversationId === 'string' && obj.conversationId.length > 0
        ? obj.conversationId
        : fallbackConversationId || '',
    sequenceNo: seq,
    clientMessageId:
      typeof obj.clientMessageId === 'string' ? obj.clientMessageId : null,
    senderType,
    senderName: typeof obj.senderName === 'string' ? obj.senderName : undefined,
    content: typeof obj.content === 'string' ? obj.content : '',
    createdAt:
      typeof obj.createdAt === 'string' && obj.createdAt.length > 0
        ? obj.createdAt
        : new Date().toISOString(),
    suggestedProducts: Array.isArray(obj.suggestedProducts)
      ? (obj.suggestedProducts as RestMessageDto['suggestedProducts'])
      : undefined,
    quickReplies: Array.isArray(obj.quickReplies)
      ? obj.quickReplies.filter((x): x is string => typeof x === 'string')
      : undefined
  };
}

export function parseStompPayload(rawBody: string): StompChatEvent | null {
  if (!rawBody || rawBody.trim().length === 0) {
    return null;
  }
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawBody) as unknown;
  } catch (_err) {
    return null;
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return null;
  }
  const obj = parsed as Record<string, unknown>;
  const rawType = typeof obj.type === 'string' ? obj.type.toUpperCase() : '';
  const conversationId =
    typeof obj.conversationId === 'string' ? obj.conversationId : undefined;
  const status = isConversationState(obj.status)
    ? obj.status
    : isConversationState(obj.state)
      ? obj.state
      : undefined;

  const nestedMsgObj =
    obj.message && typeof obj.message === 'object' && !Array.isArray(obj.message)
      ? (obj.message as Record<string, unknown>)
      : null;
  const message = nestedMsgObj
    ? parseRestMessageFromObj(nestedMsgObj, conversationId)
    : parseRestMessageFromObj(obj, conversationId);

  if (rawType === 'STORE_RESET') {
    return { type: 'STORE_RESET' };
  }
  if (rawType === 'CONVERSATION_UPDATED') {
    return {
      type: 'CONVERSATION_UPDATED',
      conversationId,
      status,
      message
    };
  }
  if (rawType === 'MESSAGE_CREATED' || message) {
    return {
      type: 'MESSAGE_CREATED',
      conversationId: conversationId || message?.conversationId,
      status,
      message
    };
  }
  if (status) {
    return {
      type: 'CONVERSATION_UPDATED',
      conversationId,
      status
    };
  }
  return null;
}

export function createNoopStompHandle(
  initialState: WsConnectionState = 'CONNECTED'
): StompConnectionHandle {
  let state: WsConnectionState = initialState;
  return {
    disconnect(): void {
      state = 'DISCONNECTED';
    },
    getState(): WsConnectionState {
      return state;
    }
  };
}

function createMockStompConnection(
  options: StompSubscribeOptions
): StompConnectionHandle {
  let disposed = false;
  let simulatedDisconnected = Boolean(options.isMockDisconnected?.());
  let state: WsConnectionState = simulatedDisconnected ? 'DISCONNECTED' : 'CONNECTED';

  options.onStateChange(
    state,
    simulatedDisconnected ? 'WS_DISCONNECTED' : undefined
  );

  const unsubscribe = subscribeRealtime((event) => {
    if (disposed) {
      return;
    }
    if (event.type === 'STORE_RESET') {
      options.onEvent({ type: 'STORE_RESET' });
      return;
    }
    if (simulatedDisconnected) {
      return;
    }
    if (
      options.role === 'GUEST' &&
      options.conversationId &&
      event.conversationId !== options.conversationId
    ) {
      return;
    }
    if (event.type === 'MESSAGE_CREATED' || event.type === 'CONVERSATION_UPDATED') {
      options.onEvent({
        type: event.type,
        conversationId: event.conversationId,
        status: event.conversation ? event.conversation.state : undefined,
        message: event.message ? toRestMessage(event.message) : undefined
      });
    }
  });

  return {
    disconnect(): void {
      disposed = true;
      state = 'DISCONNECTED';
      unsubscribe();
    },
    getState(): WsConnectionState {
      return state;
    },
    setSimulatedDisconnected(disconnected: boolean): void {
      if (disposed || disconnected === simulatedDisconnected) {
        return;
      }
      simulatedDisconnected = disconnected;
      if (disconnected) {
        state = 'DISCONNECTED';
        options.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
      } else {
        state = 'RECONNECTING';
        options.onStateChange('RECONNECTING');
        state = 'CONNECTED';
        options.onStateChange('CONNECTED');
        if (options.onReconnected) {
          options.onReconnected();
        }
      }
    }
  };
}

function createRealStompConnection(
  options: StompSubscribeOptions
): StompConnectionHandle {
  let disposed = false;
  let state: WsConnectionState = 'CONNECTING';
  let reconnectAttempt = 0;
  let hadDisconnect = false;
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null;

  const baseBackoffMs = options.baseBackoffMs ?? 1000;
  const maxBackoffMs = options.maxBackoffMs ?? 15000;
  const brokerURL = resolveWsBrokerUrl(options.brokerUrl);
  const destination = resolveStompDestination(
    options.role,
    options.conversationId,
    options.destination
  );
  const authHeader =
    options.role === 'GUEST'
      ? `Guest ${options.token.trim()}`
      : `Bearer ${options.token.trim()}`;

  const clearReconnectTimer = (): void => {
    if (reconnectTimer !== null) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
  };

  const client = new Client({
    brokerURL,
    stompVersions: new Versions(['1.2']),
    connectHeaders: {
      host: new URL(brokerURL).hostname,
      Authorization: authHeader
    },
    reconnectDelay: 0,
    heartbeatIncoming: 10000,
    heartbeatOutgoing: 10000
  });

  const scheduleReconnect = (): void => {
    if (disposed || reconnectTimer !== null) {
      return;
    }
    hadDisconnect = true;
    const waitMs = computeReconnectBackoffMs(
      reconnectAttempt,
      baseBackoffMs,
      maxBackoffMs
    );
    reconnectAttempt += 1;
    state = 'DISCONNECTED';
    options.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');

    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      if (disposed) {
        return;
      }
      state = 'RECONNECTING';
      options.onStateChange('RECONNECTING');
      try {
        client.activate();
      } catch (_err) {
        scheduleReconnect();
      }
    }, waitMs);
  };

  client.onConnect = () => {
    if (disposed) {
      void client.deactivate();
      return;
    }
    clearReconnectTimer();
    const shouldTriggerBackfill = hadDisconnect;
    hadDisconnect = false;
    reconnectAttempt = 0;
    state = 'CONNECTED';
    options.onStateChange('CONNECTED');

    client.subscribe(destination, (frame: IMessage) => {
      if (disposed) {
        return;
      }
      const evt = parseStompPayload(frame.body);
      if (evt) {
        options.onEvent(evt);
      }
    });

    if (shouldTriggerBackfill && options.onReconnected) {
      options.onReconnected();
    }
  };

  client.onStompError = () => {
    if (!disposed) {
      void client.deactivate();
      scheduleReconnect();
    }
  };

  client.onWebSocketClose = () => {
    if (!disposed) {
      scheduleReconnect();
    }
  };

  client.onWebSocketError = () => {
    if (!disposed) {
      scheduleReconnect();
    }
  };

  options.onStateChange('CONNECTING');
  try {
    client.activate();
  } catch (_err) {
    scheduleReconnect();
  }

  return {
    disconnect(): void {
      disposed = true;
      clearReconnectTimer();
      state = 'DISCONNECTED';
      void client.deactivate();
    },
    getState(): WsConnectionState {
      return state;
    }
  };
}

export function connectChatStomp(
  options: StompSubscribeOptions
): StompConnectionHandle {
  const mode = options.mode || getApiMode();
  return mode === 'real'
    ? createRealStompConnection(options)
    : createMockStompConnection(options);
}
