package com.example.Back_end.service;

import java.util.Map;
import java.util.Collection;
import java.util.UUID;

public interface UnreadCounterService {
    void increment(UUID userId, UUID chatId);
    long get(UUID userId, UUID chatId);
    Map<UUID, Long> getAll(UUID userId, Collection<UUID> chatIds);
    Map<UUID, Long> rebuild(UUID userId);
    void refreshChat(UUID userId, UUID chatId);
}
