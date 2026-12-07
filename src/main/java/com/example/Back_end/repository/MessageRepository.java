package com.example.Back_end.repository;

import com.example.Back_end.entity.Message;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    Optional<Message> findBySenderIdAndClientMessageId(UUID senderId, String clientMessageId);
    @EntityGraph(attributePaths = { "sender", "conversation" })
    Optional<Message> findWithSenderById(UUID id);
    boolean existsByIdAndConversationId(UUID id, UUID conversationId);
    @Query("select m from Message m where m.conversation.id = :conversationId "
            + "and (m.expiresAt is null or m.expiresAt > :now) order by m.sentAt desc, m.id desc")
    org.springframework.data.domain.Page<Message> findVisibleByConversationId(
            @Param("conversationId") UUID conversationId, @Param("now") java.time.OffsetDateTime now,
            org.springframework.data.domain.Pageable pageable);
    @Query("select m from Message m where m.conversation.id = :conversationId "
            + "and (m.expiresAt is null or m.expiresAt > :now) "
            + "and (:beforeId is null or m.sentAt < (select b.sentAt from Message b where b.id = :beforeId) "
            + "or (m.sentAt = (select b.sentAt from Message b where b.id = :beforeId) and m.id < :beforeId)) "
            + "order by m.sentAt desc, m.id desc")
    List<Message> findMessagesBeforeCursor(@Param("conversationId") UUID conversationId,
            @Param("beforeId") UUID beforeId, @Param("now") java.time.OffsetDateTime now,
            org.springframework.data.domain.Pageable pageable);
    List<Message> findByConversationIdOrderBySentAtDesc(UUID conversationId);
    org.springframework.data.domain.Page<Message> findByConversationIdOrderBySentAtDesc(UUID conversationId, org.springframework.data.domain.Pageable pageable);
    @Query("select m from Message m join fetch m.sender where m.conversation.id in :conversationIds "
            + "and (m.expiresAt is null or m.expiresAt > :now) and m.sentAt = "
            + "(select max(m2.sentAt) from Message m2 where m2.conversation.id = m.conversation.id "
            + "and (m2.expiresAt is null or m2.expiresAt > :now))")
    List<Message> findLatestForConversations(@Param("conversationIds") java.util.Collection<UUID> conversationIds,
            @Param("now") java.time.OffsetDateTime now);

    @Query("select m.id from Message m where m.expiresAt <= :now "
            + "and (m.body is not null or m.deletedAt is null or exists "
            + "(select r.id.messageId from MessageReceipt r where r.id.messageId = m.id "
            + "and r.status = com.example.Back_end.enums.MessageStatus.PENDING)) "
            + "order by m.expiresAt asc, m.id asc")
    List<UUID> findExpiredMessageIds(@Param("now") java.time.OffsetDateTime now, Pageable pageable);

    @Modifying
    @Transactional
    @Query("update Message m set m.body = null, m.deletedAt = coalesce(m.deletedAt, :now) where m.id in :ids")
    int nullifyMessageContent(@Param("ids") List<UUID> ids, @Param("now") java.time.OffsetDateTime now);

    long countByExpiresAtIsNotNullAndExpiresAtLessThanEqual(java.time.OffsetDateTime now);
}
