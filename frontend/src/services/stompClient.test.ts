import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { connectChatStomp, type StompConnectionHandle } from './stompClient';

// Use the installed STOMP client to serialize frames; replace only its transport.
class TestSocket {
  static instances: TestSocket[] = [];
  readyState = 0;
  binaryType = 'arraybuffer';
  onopen?: () => void;
  onmessage?: (event: { data: string }) => void;
  onclose?: (event: { code: number }) => void;
  onerror?: () => void;
  sent: string[] = [];

  constructor(public url: string, public protocols: string[]) {
    TestSocket.instances.push(this);
  }

  open(): void {
    this.readyState = 1;
    this.onopen?.();
  }

  send(frame: string): void {
    this.sent.push(frame);
  }

  receive(frame: string): void {
    this.onmessage?.({ data: frame });
  }

  close(): void {
    this.readyState = 3;
    this.onclose?.({ code: 1000 });
  }
}

function headers(frame: string): Record<string, string> {
  return Object.fromEntries(frame.split('\n').slice(1).filter((line) => line.includes(':')).map((line) => {
    const colon = line.indexOf(':');
    return [line.slice(0, colon), line.slice(colon + 1)];
  }));
}

const principals = [
  { name: 'Guest', role: 'GUEST' as const, scheme: 'Guest' },
  { name: 'Staff', role: 'STAFF' as const, scheme: 'Bearer' },
  { name: 'Admin', role: 'STAFF' as const, scheme: 'Bearer' }
];

describe('INT-FE-P0.2 STOMP CONNECT wire contract', () => {
  const handles: StompConnectionHandle[] = [];

  beforeEach(() => {
    vi.useFakeTimers();
    TestSocket.instances = [];
    vi.stubGlobal('WebSocket', TestSocket);
    vi.stubEnv('VITE_WS_GUEST_DESTINATION', '/user/queue/conversations/{conversationId}/messages');
    vi.stubEnv('VITE_WS_STAFF_DESTINATION', '/user/queue/staff-events');
  });

  afterEach(() => {
    handles.splice(0).forEach((handle) => handle.disconnect());
    TestSocket.instances.forEach((socket) => socket.close());
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.unstubAllEnvs();
  });

  async function connect(role: 'GUEST' | 'STAFF', brokerUrl = 'ws://127.0.0.1:5173/ws/chat') {
    const onStateChange = vi.fn();
    const handle = connectChatStomp({
      mode: 'real', role, token: '  synthetic-token  ',
      conversationId: '00000001-1111-4111-8111-000000000001',
      brokerUrl, onEvent: vi.fn(), onStateChange
    });
    handles.push(handle);
    await Promise.resolve();
    const socket = TestSocket.instances[TestSocket.instances.length - 1];
    socket.open();
    return { handle, socket, onStateChange };
  }

  it.each(principals)('$name sends a nonblank host and advertises only STOMP 1.2', async ({ role, scheme }) => {
    const { socket } = await connect(role);
    expect(socket.sent[0].startsWith('CONNECT\n')).toBe(true);
    expect(headers(socket.sent[0])).toMatchObject({
      host: '127.0.0.1', Authorization: `${scheme} synthetic-token`,
      'accept-version': '1.2', 'heart-beat': '10000,10000'
    });
    expect(socket.protocols).toEqual(['v12.stomp']);
  });

  it('derives host from the resolved broker hostname when using wss and a custom port', async () => {
    const { socket } = await connect('GUEST', 'wss://chat.example.test:9443/ws/chat');
    expect(headers(socket.sent[0]).host).toBe('chat.example.test');
  });

  it.each(principals)('$name subscribes after CONNECTED and stays connected with broker heartbeats', async ({ role }) => {
    const { socket, handle, onStateChange } = await connect(role);
    expect(socket.sent).toHaveLength(1);
    expect(handle.getState()).toBe('CONNECTING');

    socket.receive('CONNECTED\nversion:1.2\nheart-beat:10000,10000\n\n\0');

    const subscription = socket.sent.find((frame) => frame.startsWith('SUBSCRIBE\n'));
    expect(subscription).toBeDefined();
    expect(headers(subscription!).destination).toBe(role === 'GUEST'
      ? '/user/queue/conversations/00000001-1111-4111-8111-000000000001/messages'
      : '/user/queue/staff-events');
    for (let tick = 0; tick < 6; tick += 1) {
      await vi.advanceTimersByTimeAsync(5000);
      socket.receive('\n');
    }
    expect(handle.getState()).toBe('CONNECTED');
    expect(TestSocket.instances).toHaveLength(1);
    expect(onStateChange.mock.calls.map(([state]) => state)).toEqual(['CONNECTING', 'CONNECTED']);
    expect(socket.sent.filter((frame) => frame.startsWith('CONNECT\n'))).toHaveLength(1);
  });
});
