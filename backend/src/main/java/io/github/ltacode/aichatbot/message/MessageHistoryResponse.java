package io.github.ltacode.aichatbot.message;

import java.util.List;

public record MessageHistoryResponse(List<CustomerMessageResponse> messages, String nextSeq, boolean hasMore) { }
