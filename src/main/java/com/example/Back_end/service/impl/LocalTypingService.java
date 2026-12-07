package com.example.Back_end.service.impl;

import com.example.Back_end.service.TypingService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class LocalTypingService implements TypingService {
    private static final long TTL_MILLIS = 5_000;
    private final ConcurrentHashMap<String, Long> active = new ConcurrentHashMap<>();

    @Override
    public void setTyping(UUID chatId, UUID userId, boolean typing) {
        long now = System.currentTimeMillis();
        active.entrySet().removeIf(entry -> entry.getValue() <= now);
        String key = key(chatId, userId);
        if (typing) {
            active.put(key, now + TTL_MILLIS);
        } else {
            active.remove(key);
        }
    }

    @Override
    public boolean isTyping(UUID chatId, UUID userId) {
        Long expiresAt = active.get(key(chatId, userId));
        if (expiresAt == null || expiresAt <= System.currentTimeMillis()) {
            active.remove(key(chatId, userId));
            return false;
        }
        return true;
    }

    private String key(UUID chatId, UUID userId) {
        return chatId + ":" + userId;
    }
}
