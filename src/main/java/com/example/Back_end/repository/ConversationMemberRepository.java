package com.example.Back_end.repository;

import com.example.Back_end.entity.ConversationMember;
import com.example.Back_end.entity.ConversationMemberId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface ConversationMemberRepository extends JpaRepository<ConversationMember, ConversationMemberId> {
    @EntityGraph(attributePaths = "conversation")
    List<ConversationMember> findByUserId(UUID userId);
    @EntityGraph(attributePaths = {"user", "conversation"})
    List<ConversationMember> findByConversationId(UUID conversationId);
    @EntityGraph(attributePaths = {"user", "conversation"})
    List<ConversationMember> findByConversationIdIn(java.util.Collection<UUID> conversationIds);
    boolean existsByConversationIdAndUserId(UUID conversationId, UUID userId);
}
