package com.example.Back_end.repository;

import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.entity.MessageReceiptId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.EntityGraph;
import com.example.Back_end.enums.MessageStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Pageable;

public interface MessageReceiptRepository extends JpaRepository<MessageReceipt, MessageReceiptId> {
    List<MessageReceipt> findByUserId(UUID userId);
    List<MessageReceipt> findByMessageId(UUID messageId);

    @Query("select r from MessageReceipt r where r.id.messageId in :messageIds")
    List<MessageReceipt> findReceiptsForMessages(@Param("messageIds") List<UUID> messageIds);

    @Query("select r.id.messageId, r.message.sender.id from MessageReceipt r "
            + "where r.id.userId = :userId and r.message.conversation.id = :chatId "
            + "and r.message.sender.id <> :userId and r.status = com.example.Back_end.enums.MessageStatus.READ "
            + "and (r.message.sentAt < (select b.sentAt from Message b where b.id = :upToMessageId) "
            + "or (r.message.sentAt = (select b.sentAt from Message b where b.id = :upToMessageId) "
            + "and r.message.id <= :upToMessageId))")
    List<Object[]> findReadReceiptsThrough(@Param("chatId") UUID chatId,
            @Param("upToMessageId") UUID upToMessageId, @Param("userId") UUID userId);

    @EntityGraph(attributePaths = { "message", "user" })
    List<MessageReceipt> findByMessageIdAndStatus(UUID messageId, MessageStatus status);

    @Modifying
    @Query("update MessageReceipt r set r.status = com.example.Back_end.enums.MessageStatus.DELIVERED, r.deliveredAt = :at "
            + "where r.id.messageId = :messageId and r.id.userId = :userId "
            + "and r.status = com.example.Back_end.enums.MessageStatus.PENDING "
            + "and (r.message.expiresAt is null or r.message.expiresAt > :at)")
    int markPendingDelivered(@Param("messageId") UUID messageId, @Param("userId") UUID userId,
            @Param("at") java.time.OffsetDateTime at);

    @Modifying
    @Query("update MessageReceipt r set r.status = com.example.Back_end.enums.MessageStatus.READ, "
            + "r.deliveredAt = coalesce(r.deliveredAt, :at), r.readAt = :at "
            + "where r.id.messageId = :messageId and r.id.userId = :userId "
            + "and r.status in (com.example.Back_end.enums.MessageStatus.PENDING, com.example.Back_end.enums.MessageStatus.DELIVERED) "
            + "and (r.message.expiresAt is null or r.message.expiresAt > :at)")
    int markPendingOrDeliveredRead(@Param("messageId") UUID messageId, @Param("userId") UUID userId,
            @Param("at") java.time.OffsetDateTime at);

    @Modifying
    @Query("update MessageReceipt r set r.status = com.example.Back_end.enums.MessageStatus.EXPIRED "
            + "where r.id.messageId = :messageId and r.status = com.example.Back_end.enums.MessageStatus.PENDING")
    int markPendingExpired(@Param("messageId") UUID messageId);

    @Modifying
    @Transactional
    @Query("update MessageReceipt r set r.deliveryAttempts = r.deliveryAttempts + 1, r.lastAttemptAt = :at "
            + "where r.id.messageId = :messageId and r.id.userId = :userId "
            + "and r.status = com.example.Back_end.enums.MessageStatus.PENDING")
    int recordPushAttempt(@Param("messageId") UUID messageId, @Param("userId") UUID userId,
            @Param("at") java.time.OffsetDateTime at);

    @Query("select r from MessageReceipt r join fetch r.message m join fetch m.conversation "
            + "join fetch m.sender where r.id.userId = :userId "
            + "and r.status = com.example.Back_end.enums.MessageStatus.PENDING "
            + "and (m.expiresAt is null or m.expiresAt > :now) "
            + "and (:afterId is null or m.sentAt > (select c.sentAt from Message c where c.id = :afterId) "
            + "or (m.sentAt = (select c.sentAt from Message c where c.id = :afterId) and m.id > :afterId)) "
            + "order by m.sentAt asc, m.id asc")
    List<MessageReceipt> findPendingForUserAfter(@Param("userId") UUID userId, @Param("afterId") UUID afterId,
            @Param("now") java.time.OffsetDateTime now, Pageable pageable);

    @Modifying
    @Transactional
    @Query("update MessageReceipt r set r.deliveryAttempts = 0, r.lastAttemptAt = null "
            + "where r.id.userId = :userId and r.status = com.example.Back_end.enums.MessageStatus.PENDING")
    int resetPendingAttempts(@Param("userId") UUID userId);

    @Query("select r.message.conversation.id, count(r) from MessageReceipt r "
            + "where r.id.userId = :userId and r.status in "
            + "(com.example.Back_end.enums.MessageStatus.PENDING, com.example.Back_end.enums.MessageStatus.DELIVERED) "
            + "and (r.message.expiresAt is null or r.message.expiresAt > :now) "
            + "group by r.message.conversation.id")
    List<Object[]> countUnreadByChatForUser(@Param("userId") UUID userId,
            @Param("now") java.time.OffsetDateTime now);

    @Query("select count(r) from MessageReceipt r where r.id.userId = :userId "
            + "and r.message.conversation.id = :chatId and r.status in "
            + "(com.example.Back_end.enums.MessageStatus.PENDING, com.example.Back_end.enums.MessageStatus.DELIVERED) "
            + "and (r.message.expiresAt is null or r.message.expiresAt > :now)")
    long countUnreadByUserAndChat(@Param("userId") UUID userId, @Param("chatId") UUID chatId,
            @Param("now") java.time.OffsetDateTime now);

    @Modifying
    @Transactional
    @Query("update MessageReceipt r set r.status = com.example.Back_end.enums.MessageStatus.READ, "
            + "r.deliveredAt = coalesce(r.deliveredAt, :at), r.readAt = :at "
            + "where r.id.userId = :userId and r.message.conversation.id = :chatId "
            + "and (r.message.sentAt < (select b.sentAt from Message b where b.id = :upToMessageId) "
            + "or (r.message.sentAt = (select b.sentAt from Message b where b.id = :upToMessageId) "
            + "and r.message.id <= :upToMessageId)) "
            + "and (r.message.expiresAt is null or r.message.expiresAt > :at) and r.status in "
            + "(com.example.Back_end.enums.MessageStatus.PENDING, com.example.Back_end.enums.MessageStatus.DELIVERED)")
    int markChatReadThrough(@Param("chatId") UUID chatId, @Param("upToMessageId") UUID upToMessageId,
            @Param("userId") UUID userId, @Param("at") java.time.OffsetDateTime at);

    @EntityGraph(attributePaths = { "message", "message.conversation", "user" })
    @Query("select r from MessageReceipt r where r.status = com.example.Back_end.enums.MessageStatus.PENDING "
            + "and r.deliveryAttempts < :maxAttempts "
            + "and (r.message.expiresAt is null or r.message.expiresAt > :now) "
            + "order by coalesce(r.lastAttemptAt, r.message.sentAt) asc, r.message.sentAt asc")
    List<MessageReceipt> findRetryCandidates(@Param("maxAttempts") int maxAttempts,
            @Param("now") java.time.OffsetDateTime now, Pageable pageable);

    @Modifying
    @Transactional
    @Query("update MessageReceipt r set r.lastAttemptAt = :at where r.id.messageId = :messageId "
            + "and r.id.userId = :userId and r.status = com.example.Back_end.enums.MessageStatus.PENDING")
    int markRetryScheduled(@Param("messageId") UUID messageId, @Param("userId") UUID userId,
            @Param("at") java.time.OffsetDateTime at);

    @Modifying
    @Transactional
    @Query("update MessageReceipt r set r.status = com.example.Back_end.enums.MessageStatus.EXPIRED "
            + "where r.id.messageId in :messageIds and r.status = com.example.Back_end.enums.MessageStatus.PENDING")
    int expirePendingForMessages(@Param("messageIds") List<UUID> messageIds);

    @Modifying
    @Transactional
    @Query("delete from MessageReceipt r where r.id.messageId in :messageIds")
    int deleteByMessageIds(@Param("messageIds") List<UUID> messageIds);

    long countByStatus(MessageStatus status);
}
