package com.example.Back_end.service.impl;

import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.service.UnreadCounterService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocalUnreadCounterService implements UnreadCounterService {
    private final MessageReceiptRepository receipts;
    private final ConcurrentHashMap<UUID, ConcurrentHashMap<UUID, Long>> counts = new ConcurrentHashMap<>();

    public LocalUnreadCounterService(MessageReceiptRepository receipts) {
        this.receipts = receipts;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void increment(UUID userId, UUID chatId) {
        counts.computeIfAbsent(userId, ignored -> new ConcurrentHashMap<>())
                .merge(chatId, 1L, Long::sum);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public long get(UUID userId, UUID chatId) {
        Map<UUID, Long> userCounts = counts.get(userId);
        if (userCounts == null) {
            rebuild(userId);
            userCounts = counts.get(userId);
        }
        return userCounts == null ? 0 : userCounts.getOrDefault(chatId, 0L);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Map<UUID, Long> getAll(UUID userId, java.util.Collection<UUID> chatIds) {
        Map<UUID, Long> userCounts = counts.get(userId);
        if (userCounts == null) {
            rebuild(userId);
            userCounts = counts.getOrDefault(userId, new ConcurrentHashMap<>());
        }
        Map<UUID, Long> result = new HashMap<>();
        for (UUID chatId : chatIds) {
            result.put(chatId, userCounts.getOrDefault(chatId, 0L));
        }
        return Map.copyOf(result);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Map<UUID, Long> rebuild(UUID userId) {
        Map<UUID, Long> rebuilt = new HashMap<>();
        for (Object[] row : receipts.countUnreadByChatForUser(userId, java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC))) {
            rebuilt.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        counts.put(userId, new ConcurrentHashMap<>(rebuilt));
        return Map.copyOf(rebuilt);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void refreshChat(UUID userId, UUID chatId) {
        long count = receipts.countUnreadByUserAndChat(userId, chatId,
                java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
        ConcurrentHashMap<UUID, Long> userCounts = counts.computeIfAbsent(userId, ignored -> new ConcurrentHashMap<>());
        if (count == 0) {
            userCounts.remove(chatId);
            if (userCounts.isEmpty()) {
                counts.remove(userId, userCounts);
            }
        } else {
            userCounts.put(chatId, count);
        }
    }
}
