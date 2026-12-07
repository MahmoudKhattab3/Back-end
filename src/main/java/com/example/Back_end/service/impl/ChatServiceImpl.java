package com.example.Back_end.service.impl;

import com.example.Back_end.dto.request.DirectChatRequest;
import com.example.Back_end.dto.response.*;
import com.example.Back_end.entity.*;
import com.example.Back_end.exception.*;
import com.example.Back_end.repository.*;
import com.example.Back_end.service.*;
import com.example.Back_end.presence.PresenceService;
import com.example.Back_end.enums.MessageStatus;
import java.time.*;
import java.util.*;
import java.util.stream.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChatServiceImpl implements ChatService {
    private final ConversationRepository chats;
    private final ConversationMemberRepository members;
    private final ContactRepository contacts;
    private final MessageRepository messages;
    private final UserRepository users;
    private final CurrentUserService current;
    private final ChatAccessValidator access;
    private final UnreadCounterService unread;
    private final PresenceService presence;
    private final MessageReceiptRepository receipts;

    public ChatServiceImpl(ConversationRepository c, ConversationMemberRepository cm, ContactRepository cr,
            MessageRepository m, UserRepository ur, CurrentUserService u, ChatAccessValidator a,
            UnreadCounterService unread, PresenceService presence, MessageReceiptRepository receipts) {
        chats = c;
        members = cm;
        contacts = cr;
        messages = m;
        users = ur;
        current = u;
        access = a;
        this.unread = unread;
        this.presence = presence;
        this.receipts = receipts;
    }

    @Transactional(readOnly = true)
    public Page<ChatSummaryResponse> list(Pageable pageable) {
        User me = current.getCurrentUser();
        List<Conversation> all = members.findByUserId(me.getId()).stream().map(ConversationMember::getConversation)
                .toList();
        if (all.isEmpty())
            return Page.empty(pageable);
        List<UUID> ids = all.stream().map(Conversation::getId).toList();
        Map<UUID, Long> unreadCounts = unread.getAll(me.getId(), ids);
        Map<UUID, List<ConversationMember>> byChat = members.findByConversationIdIn(ids).stream()
                .collect(Collectors.groupingBy(x -> x.getConversation().getId()));
        Map<UUID, Contact> contactsByUser = contacts
                .findByOwnerIdAndContactUserIdIn(me.getId(),
                        byChat.values().stream().flatMap(Collection::stream).map(x -> x.getUser().getId()).toList())
                .stream().collect(Collectors.toMap(x -> x.getContactUser().getId(), x -> x));
        Map<UUID, Message> latest = messages.findLatestForConversations(ids, OffsetDateTime.now(ZoneOffset.UTC)).stream()
                .collect(Collectors.toMap(x -> x.getConversation().getId(), x -> x, (a, b) -> a));
        List<ChatSummaryResponse> result = all.stream()
                .map(c -> summary(c, me, byChat.get(c.getId()), contactsByUser, latest.get(c.getId()), unreadCounts))
                .sorted(Comparator.comparing(ChatSummaryResponse::lastMessageAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        int start = (int) pageable.getOffset(), end = Math.min(start + pageable.getPageSize(), result.size());
        return new PageImpl<>(start >= result.size() ? List.of() : result.subList(start, end), pageable, result.size());
    }

    @Transactional
    public ChatSummaryResponse direct(DirectChatRequest req) {
        User me = current.getCurrentUser();
        if (!contacts.existsByOwnerIdAndContactUserId(me.getId(), req.contactUserId()))
            throw new org.springframework.security.access.AccessDeniedException(
                    "You can start a direct chat only with one of your contacts");
        String key = key(me.getId(), req.contactUserId());
        Conversation chat = chats.findByDirectKey(key).orElseGet(() -> create(me, req.contactUserId(), key));
        return summary(chat, me, members.findByConversationId(chat.getId()), Map.of(), null,
                Map.of(chat.getId(), unread.get(me.getId(), chat.getId())));
    }

    @Transactional(readOnly = true)
    public Page<MessageResponse> messages(UUID id, Pageable p) {
        User me = current.getCurrentUser();
        access.assertParticipant(id, me.getId());
        Page<Message> page = messages.findVisibleByConversationId(id, OffsetDateTime.now(ZoneOffset.UTC), p);
        return new PageImpl<>(messageResponses(page.getContent(), id, me.getId()), p, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public List<MessageResponse> messagesBefore(UUID id, UUID beforeId, int limit) {
        User me = current.getCurrentUser();
        access.assertParticipant(id, me.getId());
        if (beforeId != null && !messages.existsByIdAndConversationId(beforeId, id)) {
            throw new BadRequestException("beforeId does not belong to this chat");
        }
        int boundedLimit = Math.max(1, Math.min(limit, 100));
        List<Message> page = messages.findMessagesBeforeCursor(id, beforeId, OffsetDateTime.now(ZoneOffset.UTC),
                PageRequest.of(0, boundedLimit));
        return messageResponses(page, id, me.getId());
    }

    private List<MessageResponse> messageResponses(List<Message> page, UUID chatId, UUID currentUserId) {
        List<UUID> outgoingIds = page.stream()
                .filter(message -> message.getSender() != null && message.getSender().getId().equals(currentUserId))
                .map(Message::getId).toList();
        Map<UUID, List<MessageStatus>> statuses = outgoingIds.isEmpty() ? Map.of()
                : receipts.findReceiptsForMessages(outgoingIds).stream().collect(Collectors.groupingBy(
                        receipt -> receipt.getId().getMessageId(),
                        Collectors.mapping(com.example.Back_end.entity.MessageReceipt::getStatus, Collectors.toList())));
        return page.stream().map(message -> {
            UUID senderId = message.getSender() == null ? null : message.getSender().getId();
            String status = senderId == null || !senderId.equals(currentUserId) ? "sent"
                    : deliveryStatus(statuses.getOrDefault(message.getId(), List.of()));
            return new MessageResponse(message.getId(), chatId, senderId, message.getContentType(), message.getBody(),
                    message.getSentAt(), status);
        }).toList();
    }

    private String deliveryStatus(List<MessageStatus> statuses) {
        if (statuses.isEmpty() || statuses.stream().anyMatch(status -> status == MessageStatus.PENDING)) return "sent";
        return statuses.stream().allMatch(status -> status == MessageStatus.READ) ? "read" : "delivered";
    }

    private Conversation create(User me, UUID otherId, String key) {
        User other = users.findById(otherId).orElseThrow(() -> new ResourceNotFoundException("Contact user not found"));
        Conversation c = new Conversation();
        c.setType("direct");
        c.setCreatedBy(me);
        c.setDirectKey(key);
        try {
            c = chats.saveAndFlush(c);
        } catch (DataIntegrityViolationException e) {
            return chats.findByDirectKey(key).orElseThrow(() -> e);
        }
        add(c, me);
        add(c, other);
        return c;
    }

    private void add(Conversation c, User u) {
        ConversationMember m = new ConversationMember();
        m.setId(new ConversationMemberId(c.getId(), u.getId()));
        m.setConversation(c);
        m.setUser(u);
        m.setJoinedAt(OffsetDateTime.now(ZoneOffset.UTC));
        members.save(m);
    }

    private ChatSummaryResponse summary(Conversation c, User me, List<ConversationMember> ms, Map<UUID, Contact> cs,
            Message last, Map<UUID, Long> unreadCounts) {
        User other = ms.stream().map(ConversationMember::getUser).filter(u -> !u.getId().equals(me.getId())).findFirst()
                .orElse(null);
        String title = "direct".equalsIgnoreCase(c.getType()) && other != null
                ? (cs.containsKey(other.getId()) && cs.get(other.getId()).getNickname() != null
                        ? cs.get(other.getId()).getNickname()
                        : other.getName())
                : c.getTitle();
        String image = other == null ? null
                : (other.getProfilePhoto() == null ? null : "/uploads/" + other.getProfilePhoto());
        MessagePreviewResponse preview = last == null ? null
                : new MessagePreviewResponse(last.getBody(), last.getSentAt(),
                        last.getSender() == null ? null : last.getSender().getId());
        boolean online = other != null && presence.isOnline(other.getId());
        return new ChatSummaryResponse(c.getId(), c.getType(), title, image, preview,
                unreadCounts.getOrDefault(c.getId(), 0L),
                last == null ? c.getUpdatedAt() : last.getSentAt(), online,
                online || other == null ? null : other.getLastSeenAt());
    }

    private String key(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
    }
}
