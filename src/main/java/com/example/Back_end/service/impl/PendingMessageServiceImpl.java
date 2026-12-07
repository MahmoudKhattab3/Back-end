package com.example.Back_end.service.impl;

import com.example.Back_end.dto.response.PendingMessageResponse;
import com.example.Back_end.entity.Message;
import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.service.PendingMessageService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PendingMessageServiceImpl implements PendingMessageService {
    private final MessageReceiptRepository receipts;

    public PendingMessageServiceImpl(MessageReceiptRepository receipts) {
        this.receipts = receipts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PendingMessageResponse> loadPending(UUID recipientId, UUID afterId, int limit) {
        int boundedLimit = Math.max(1, Math.min(limit, 100));
        return receipts.findPendingForUserAfter(recipientId, afterId, OffsetDateTime.now(ZoneOffset.UTC),
                        PageRequest.of(0, boundedLimit))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private PendingMessageResponse toResponse(MessageReceipt receipt) {
        Message message = receipt.getMessage();
        return new PendingMessageResponse(message.getId(), message.getConversation().getId(),
                message.getSender() == null ? null : message.getSender().getId(),
                message.getContentType(), message.getBody(), message.getSentAt());
    }
}
