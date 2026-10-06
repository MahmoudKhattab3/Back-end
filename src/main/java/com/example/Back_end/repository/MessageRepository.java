package com.example.Back_end.repository;

import com.example.Back_end.entity.Message;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    List<Message> findByConversationIdOrderBySentAtDesc(UUID conversationId);
    org.springframework.data.domain.Page<Message> findByConversationIdOrderBySentAtDesc(UUID conversationId, org.springframework.data.domain.Pageable pageable);
    @Query("select m from Message m join fetch m.sender where m.conversation.id in :conversationIds and m.sentAt = (select max(m2.sentAt) from Message m2 where m2.conversation.id = m.conversation.id)")
    List<Message> findLatestForConversations(@Param("conversationIds") java.util.Collection<UUID> conversationIds);
}
