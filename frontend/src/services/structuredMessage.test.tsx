import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { normalizeMessageMetadata } from './structuredMessage';
import { createRealChatApiClient } from './realChatApiClient';
import { createStaffApiClient } from './staffApiClient';
import { ChatWidget } from '../components/ChatWidget';
import { createNoopStompHandle } from './stompClient';
import type { ChatApiClient } from './chatApiClient';
import type { ConversationState, MockNetworkFaultConfig, RestMessageDto, StaffAuthSession } from '../types/contracts';

const product = { id:'product-1',sku:'FP-001',name:'Áo thun nam Regular Logo',category:'ao_thun',price:249000,stockQty:80,
  colors:['đen','trắng'],sizes:['M','L','XL'],matchedVariant:{color:'đen',size:'L',stockQty:17} };
const bot: RestMessageDto = { messageId:'bot-1',conversationId:'qa-structured',sequenceNo:2,senderType:'BOT',
  content:'Giá 249000 VND; tổng80; đen/L17',createdAt:'2026-12-04T00:00:00Z',metadataVersion:1,replyKind:'PRODUCT',
  suggestedProducts:[product],quickReplies:['FP-001 có chất liệu gì?'],quickReplyActions:[{label:'Xem chất liệu',message:'FP-001 có chất liệu gì?'}],
  resultInfo:{displayedCount:1,matchedCount:1,hasMore:false} };
const faults: MockNetworkFaultConfig = { simulateWsDisconnected:false,simulateMlOutage:false,simulateSessionExpired:false,simulateRateLimited:false,artificialLatencyMs:0 };
const fetchMock=vi.fn();
beforeEach(()=>{ window.sessionStorage.clear();fetchMock.mockReset();vi.stubGlobal('fetch',fetchMock); });
afterEach(()=>{cleanup();vi.unstubAllGlobals();vi.restoreAllMocks();window.sessionStorage.clear();});
const respond=(body:unknown,status=200)=>fetchMock.mockResolvedValueOnce({ok:status===200,status,text:async()=>JSON.stringify(body)});
function setup(messages:RestMessageDto[]=[bot],status:ConversationState='BOT_ACTIVE',send=vi.fn().mockResolvedValue({
  messageId:'customer-new',conversationId:'qa-structured',sequenceNo:3,senderType:'CUSTOMER',content:'ack',createdAt:bot.createdAt })) {
  const client:ChatApiClient={mode:'real',createGuestSession:vi.fn().mockResolvedValue({sessionToken:'synthetic-token',conversationId:'qa-structured',status}),
    getMessages:vi.fn().mockResolvedValue({conversationId:'qa-structured',status,messages,nextSeq:messages.length?2:0,hasMore:false}),
    sendMessage:send,requestHandoff:vi.fn(),getProducts:vi.fn()};
  const view=render(<ChatWidget faultConfig={faults} syncRevision={0} apiClient={client} stompConnect={()=>createNoopStompHandle('CONNECTED')} />);
  return {client,send,...view};
}

describe('FP.3/4 Real metadata contracts',()=>{
  it('Real REST adapter keeps product/actions/kind/count without fetching current catalog',async()=>{
    respond({messages:[bot],nextSeq:'2',hasMore:false,status:'BOT_ACTIVE'});
    const page=await createRealChatApiClient().getMessages('qa-structured','synthetic-token',0);
    expect(page.messages[0]).toMatchObject(bot);expect(fetchMock).toHaveBeenCalledTimes(1);
  });
  it('old content-only history stays readable',()=>{
    const old={...bot,metadataVersion:undefined,suggestedProducts:undefined,quickReplies:undefined,quickReplyActions:undefined,replyKind:undefined,resultInfo:undefined};
    const normalized=normalizeMessageMetadata(old);expect(normalized.content).toBe(bot.content);expect(normalized.suggestedProducts).toBeUndefined();
  });
  it.each([99,0])('unknown metadata version %s falls back to original text',version=>{
    expect(normalizeMessageMetadata({...bot,metadataVersion:version})).toMatchObject({content:bot.content});
    expect(normalizeMessageMetadata({...bot,metadataVersion:version}).suggestedProducts).toBeUndefined();
  });
  it('malformed nested metadata falls back without crashing history',()=>{
    const bad={...bot,suggestedProducts:[{...product,colors:{bad:true}}]} as unknown as RestMessageDto;
    expect(normalizeMessageMetadata(bad).suggestedProducts).toBeUndefined();expect(normalizeMessageMetadata(bad).content).toBe(bot.content);
  });
  it('invalid exact pair does not become a fabricated variant',()=>{
    expect(normalizeMessageMetadata({...bot,suggestedProducts:[{...product,matchedVariant:{color:'đỏ',size:'L',stockQty:17}}]}).suggestedProducts).toBeUndefined();
  });
  it('duplicate identity is rejected before React keys can collide',()=>{
    expect(normalizeMessageMetadata({...bot,suggestedProducts:[product,product]}).suggestedProducts).toBeUndefined();
  });
  it('non-BOT metadata is ignored',()=>{
    expect(normalizeMessageMetadata({...bot,senderType:'STAFF'}).suggestedProducts).toBeUndefined();
  });
  it('API error does not synthesize Mock recommendations or retry',async()=>{
    respond({code:'VALIDATION_ERROR',message:'Test error',requestId:'qa-error'},400);
    await expect(createRealChatApiClient().getMessages('qa-structured','synthetic-token',0)).rejects.toMatchObject({httpStatus:400});
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
  it('Staff adapter keeps the same snapshot and typed context',async()=>{
    respond({messages:[{...bot,sequenceNo:'2'}],nextSeq:'2',hasMore:false,status:'AGENT_ACTIVE'});
    const session={token:'synthetic-staff',user:{id:'staff-test',fullName:'Staff QA',email:'synthetic@example.test',role:'STAFF'}} as StaffAuthSession;
    const summary={id:'qa-structured',state:'AGENT_ACTIVE'} as Parameters<ReturnType<typeof createStaffApiClient>['getConversationDetail']>[2];
    const detail=await createStaffApiClient('real').getConversationDetail(session,'qa-structured',summary);
    expect(detail.messages[0]).toMatchObject({content:bot.content,suggestedProducts:[product],quickReplyActions:bot.quickReplyActions,replyKind:'PRODUCT'});
  });
});

describe('FP.4 reuse of rich ChatWidget',()=>{
  it('shows canonical identity/price/total/pair as separate facts',async()=>{
    setup();const card=await screen.findByTestId('suggested-product-FP-001');
    expect(card).toHaveTextContent('FP-001');expect(card).toHaveTextContent('249.000đ');expect(card).toHaveTextContent('Tổng tồn kho: Còn 80');
    expect(card).toHaveTextContent('đen – L: Còn 17 sản phẩm');expect(card).toHaveTextContent('M, L, XL');
  });
  it.each([0,null])('stock %s is displayed distinctly with missing optional price',async(stock)=>{
    setup([{...bot,suggestedProducts:[{...product,stockQty:stock,price:null,matchedVariant:null}]}]);
    const card=await screen.findByTestId('suggested-product-FP-001');expect(card).toHaveTextContent(stock===0?'Hết hàng (0)':'Chưa có dữ liệu tồn kho');
    expect(card).toHaveTextContent('Chưa có dữ liệu giá');expect(card.textContent).not.toMatch(/undefined|NaN|null/);
  });
  it('multiple cards keep order and disclose a partial result set',async()=>{
    const products=[product,{...product,id:'p2',sku:'FP-002'},{...product,id:'p3',sku:'FP-003'}];
    setup([{...bot,suggestedProducts:products,resultInfo:{displayedCount:3,matchedCount:4,hasMore:true}}]);
    await screen.findByTestId('suggested-product-FP-003');
    expect(screen.getAllByTestId(/^suggested-product-/).map(e=>e.dataset.testid)).toEqual(['suggested-product-FP-001','suggested-product-FP-002','suggested-product-FP-003']);
    expect(screen.getByRole('note')).toHaveTextContent('Đang hiển thị 3 trong 4');
  });
  it('one Card action sends one canonical message even on repeated click',async()=>{
    let finish!:(v:unknown)=>void;const send=vi.fn().mockImplementation(()=>new Promise(resolve=>{finish=resolve;}));
    setup([bot],'BOT_ACTIVE',send);const button=await screen.findByRole('button',{name:'Hỏi chi tiết FP-001'});
    fireEvent.click(button);fireEvent.click(button);expect(send).toHaveBeenCalledTimes(1);expect(send.mock.calls[0][2].content).toBe('Xem chi tiết FP-001');
    finish({messageId:'sent',conversationId:'qa-structured',sequenceNo:3,senderType:'CUSTOMER',content:'Xem chi tiết FP-001',createdAt:bot.createdAt});
    await waitFor(()=>expect(button).not.toBeDisabled());
  });
  it('Quick Reply uses the message, not its visible label',async()=>{
    const {send}=setup();fireEvent.click(await screen.findByRole('button',{name:'Xem chất liệu'}));
    await waitFor(()=>expect(send).toHaveBeenCalledTimes(1));expect(send.mock.calls[0][2].content).toBe('FP-001 có chất liệu gì?');
  });
  it.each(['WAITING_AGENT','AGENT_ACTIVE','CLOSED'] as const)('%s cannot activate old bot actions',async status=>{
    const {send}=setup([bot],status);const action=await screen.findByRole('button',{name:'Hỏi chi tiết FP-001'});
    expect(action).toBeDisabled();expect(screen.getByRole('button',{name:'Xem chất liệu'})).toBeDisabled();fireEvent.click(action);expect(send).not.toHaveBeenCalled();
  });
  it('history remount restores cards/actions without sending a greeting or re-querying catalog',async()=>{
    const first=setup();await screen.findByTestId('suggested-product-FP-001');first.unmount();
    const second=setup();expect(await screen.findByTestId('suggested-product-FP-001')).toHaveTextContent('249.000đ');
    expect(screen.getByRole('button',{name:'Xem chất liệu'})).toBeEnabled();expect(second.send).not.toHaveBeenCalled();expect(second.client.getProducts).not.toHaveBeenCalled();
  });
  it('no-result/old text remains visible without fake cards and HTML stays literal',async()=>{
    const content='<script>window.fp34Injected=true</script> Không có sản phẩm phù hợp';
    setup([{...bot,content,metadataVersion:undefined,suggestedProducts:[],quickReplies:[],quickReplyActions:undefined,resultInfo:undefined}]);
    expect(await screen.findByText(content)).toBeInTheDocument();expect(screen.queryByTestId('bot-suggested-products')).toBeNull();
    expect(document.querySelector('script')).toBeNull();expect((window as unknown as Record<string,unknown>).fp34Injected).toBeUndefined();
  });
  it('only the latest BOT quick actions stay actionable',async()=>{
    setup([bot,{...bot,messageId:'bot-2',sequenceNo:4}]);
    await waitFor(()=>expect(screen.getAllByRole('button',{name:'Xem chất liệu'})).toHaveLength(2));
    const actions=screen.getAllByRole('button',{name:'Xem chất liệu'});expect(actions[0]).toBeDisabled();expect(actions[1]).toBeEnabled();
  });
});
