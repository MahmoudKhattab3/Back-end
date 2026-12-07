package com.example.Back_end.service.impl;

import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.service.ReceiptService;
import com.example.Back_end.exception.BadRequestException;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.repository.AttachmentRepository;
import com.example.Back_end.service.ChatAccessValidator;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReceiptServiceImpl implements ReceiptService {
    private final MessageReceiptRepository receipts;
    private final MessageRepository messages;
    private final ChatAccessValidator access;
    private final AttachmentRepository attachments;

    public ReceiptServiceImpl(MessageReceiptRepository receipts, MessageRepository messages,
            ChatAccessValidator access, AttachmentRepository attachments) {
        this.receipts = receipts;
        this.messages = messages;
        this.access = access;
        this.attachments = attachments;
    }

    @Override
    @Transactional
    public boolean markDelivered(UUID messageId, UUID recipientId) {
        return receipts.markPendingDelivered(messageId, recipientId, now()) == 1;
    }

    @Override
    @Transactional
    public boolean markRead(UUID messageId, UUID recipientId) {
        return receipts.markPendingOrDeliveredRead(messageId, recipientId, now()) == 1;
    }

    @Override
    @Transactional
    public boolean markExpired(UUID messageId) {
        return receipts.markPendingExpired(messageId) > 0;
    }

    @Override
    @Transactional
    public int markReadThrough(UUID chatId, UUID upToMessageId, UUID recipientId) {
        access.assertParticipant(chatId, recipientId);
        if (!messages.existsByIdAndConversationId(upToMessageId, chatId)) {
            throw new BadRequestException("upToMessageId does not belong to this chat");
        }
        return receipts.markChatReadThrough(chatId, upToMessageId, recipientId, now());
    }

    @Override
    @Transactional
    public int expireBatch(OffsetDateTime at, int batchSize, String expiredContentPolicy) {
        var ids = messages.findExpiredMessageIds(at, org.springframework.data.domain.PageRequest.of(0,
                Math.max(1, Math.min(batchSize, 500))));
        if (ids.isEmpty()) {
            return 0;
        }
        receipts.expirePendingForMessages(ids);
        if ("DELETE".equalsIgnoreCase(expiredContentPolicy)) {
            attachments.deleteByMessageIds(ids);
            receipts.deleteByMessageIds(ids);
            messages.deleteAllByIdInBatch(ids);
        } else {
            messages.nullifyMessageContent(ids, at);
        }
        return ids.size();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
