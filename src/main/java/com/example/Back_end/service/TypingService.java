package com.example.Back_end.service;

import java.util.UUID;

public interface TypingService {
    void setTyping(UUID chatId, UUID userId, boolean typing);
    boolean isTyping(UUID chatId, UUID userId);
}
