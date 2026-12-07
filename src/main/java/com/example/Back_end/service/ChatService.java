package com.example.Back_end.service;

import com.example.Back_end.dto.request.DirectChatRequest;
import com.example.Back_end.dto.response.*;
import java.util.UUID;
import java.util.List;
import org.springframework.data.domain.*;

public interface ChatService {
    Page<ChatSummaryResponse> list(Pageable pageable);

    ChatSummaryResponse direct(DirectChatRequest request);

    Page<MessageResponse> messages(UUID id, Pageable pageable);

    List<MessageResponse> messagesBefore(UUID id, UUID beforeId, int limit);
}
