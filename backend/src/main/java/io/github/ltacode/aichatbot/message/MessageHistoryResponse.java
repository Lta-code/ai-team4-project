package io.github.ltacode.aichatbot.message;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MessageHistoryResponse(List<CustomerMessageResponse> messages, String nextSeq, boolean hasMore, String status,
                                     io.github.ltacode.aichatbot.customer.CustomerIdentity customer) {
    public MessageHistoryResponse(List<CustomerMessageResponse> messages,String nextSeq,boolean hasMore,String status) {
        this(messages,nextSeq,hasMore,status,null);
    }
    public MessageHistoryResponse(List<CustomerMessageResponse> messages, String nextSeq, boolean hasMore) {
        this(messages, nextSeq, hasMore, null);
    }
}
