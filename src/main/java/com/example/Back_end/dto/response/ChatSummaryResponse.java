package com.example.Back_end.dto.response;
import java.time.OffsetDateTime;
import java.util.UUID;
public record ChatSummaryResponse(UUID chatId, String type, String title, String image, MessagePreviewResponse lastMessage,
        long unreadCount, OffsetDateTime lastMessageAt, boolean online, OffsetDateTime lastSeenAt) { }
