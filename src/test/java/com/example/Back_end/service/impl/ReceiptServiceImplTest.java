package com.example.Back_end.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.Back_end.repository.AttachmentRepository;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.service.ChatAccessValidator;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReceiptServiceImplTest {
    @Mock MessageReceiptRepository receipts;
    @Mock MessageRepository messages;
    @Mock ChatAccessValidator access;
    @Mock AttachmentRepository attachments;
    private ReceiptServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ReceiptServiceImpl(receipts, messages, access, attachments);
    }

    @Test
    void duplicateDeliveredAcknowledgementIsNoOp() {
        UUID messageId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(receipts.markPendingDelivered(org.mockito.ArgumentMatchers.eq(messageId),
                org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.any())).thenReturn(0, 1);

        assertFalse(service.markDelivered(messageId, userId));
        assertTrue(service.markDelivered(messageId, userId));
    }

    @Test
    void readUpToChecksChatMembershipAndDelegatesMonotonicTransition() {
        UUID chatId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID upTo = UUID.randomUUID();
        when(messages.existsByIdAndConversationId(upTo, chatId)).thenReturn(true);
        when(receipts.markChatReadThrough(org.mockito.ArgumentMatchers.eq(chatId),
                org.mockito.ArgumentMatchers.eq(upTo), org.mockito.ArgumentMatchers.eq(userId),
                org.mockito.ArgumentMatchers.any())).thenReturn(3);

        assertEquals(3, service.markReadThrough(chatId, upTo, userId));
        verify(access).assertParticipant(chatId, userId);
    }
}
