package com.example.Back_end.service;

import com.example.Back_end.dto.response.PendingMessageResponse;
import java.util.List;
import java.util.UUID;

public interface PendingMessageService {
    List<PendingMessageResponse> loadPending(UUID recipientId, UUID afterId, int limit);
}
