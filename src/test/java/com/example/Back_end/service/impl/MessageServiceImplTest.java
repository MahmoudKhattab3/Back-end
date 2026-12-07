package com.example.Back_end.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.Back_end.dto.request.SendMessageRequest;
import com.example.Back_end.dto.response.ServerAckResponse;
import com.example.Back_end.entity.Conversation;
import com.example.Back_end.entity.ConversationMember;
import com.example.Back_end.entity.Message;
import com.example.Back_end.entity.OutboxEvent;
import com.example.Back_end.entity.User;
import com.example.Back_end.enums.MessageType;
import com.example.Back_end.repository.ConversationMemberRepository;
import com.example.Back_end.repository.ConversationRepository;
import com.example.Back_end.repository.MessageReceiptRepository;
import com.example.Back_end.repository.MessageRepository;
import com.example.Back_end.repository.OutboxEventRepository;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.service.ChatAccessValidator;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class MessageServiceImplTest {
    @Mock MessageRepository messages;
    @Mock MessageReceiptRepository receipts;
    @Mock OutboxEventRepository outbox;
    @Mock ConversationRepository conversations;
    @Mock ConversationMemberRepository members;
    @Mock UserRepository users;
    @Mock ChatAccessValidator access;
    @Mock ApplicationEventPublisher applicationEvents;
    private MessageServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new MessageServiceImpl(messages, receipts, outbox, conversations, members, users,
                access, applicationEvents, 4_000, 30);
    }

    @Test
    void repeatedClientMessageIdReturnsOriginalServerAckWithoutCreatingRows() {
        UUID senderId = UUID.randomUUID();
        UUID chatId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        OffsetDateTime sentAt = OffsetDateTime.now();
        Message existing = mock(Message.class);
        Conversation conversation = mock(Conversation.class);
        when(conversation.getId()).thenReturn(chatId);
        when(existing.getId()).thenReturn(messageId);
        when(existing.getConversation()).thenReturn(conversation);
        when(existing.getSentAt()).thenReturn(sentAt);
        when(messages.findBySenderIdAndClientMessageId(senderId, clientId.toString()))
                .thenReturn(Optional.of(existing));

        ServerAckResponse ack = service.send(senderId,
                new SendMessageRequest(clientId, chatId, MessageType.TEXT, "opaque payload"));

        assertEquals(messageId, ack.messageId());
        assertEquals(clientId, ack.clientMessageId());
        verify(messages, never()).saveAndFlush(any());
        verify(receipts, never()).saveAll(any());
        verify(outbox, never()).save(any());
    }

    @Test
    void outboxPayloadContainsIdentifiersAndNeverMessageContent() {
        UUID senderId = UUID.randomUUID();
        UUID recipientId = UUID.randomUUID();
        UUID chatId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        String secretContent = "PRIVATE_MESSAGE_BODY_123";
        OffsetDateTime sentAt = OffsetDateTime.now();
        Conversation conversation = mock(Conversation.class);
        User recipient = mock(User.class);
        ConversationMember member = mock(ConversationMember.class);
        Message saved = mock(Message.class);
        when(messages.findBySenderIdAndClientMessageId(senderId, clientId.toString())).thenReturn(Optional.empty());
        when(conversations.getReferenceById(chatId)).thenReturn(conversation);
        when(users.getReferenceById(senderId)).thenReturn(mock(User.class));
        when(users.getReferenceById(recipientId)).thenReturn(recipient);
        when(recipient.getId()).thenReturn(recipientId);
        when(member.getUser()).thenReturn(recipient);
        when(members.findByConversationId(chatId)).thenReturn(List.of(member));
        when(messages.saveAndFlush(any(Message.class))).thenReturn(saved);
        when(saved.getId()).thenReturn(messageId);
        when(saved.getSentAt()).thenReturn(sentAt);

        service.send(senderId, new SendMessageRequest(clientId, chatId, MessageType.TEXT, secretContent));

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(messages).saveAndFlush(messageCaptor.capture());
        assertEquals(secretContent, messageCaptor.getValue().getBody());
        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).save(eventCaptor.capture());
        assertTrue(eventCaptor.getValue().getPayload().contains(messageId.toString()));
        assertTrue(eventCaptor.getValue().getPayload().contains(chatId.toString()));
        assertFalse(eventCaptor.getValue().getPayload().contains(secretContent));
    }
}
