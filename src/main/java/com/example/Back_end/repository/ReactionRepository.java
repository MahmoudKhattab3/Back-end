package com.example.Back_end.repository;

import com.example.Back_end.entity.Reaction;
import com.example.Back_end.entity.ReactionId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReactionRepository extends JpaRepository<Reaction, ReactionId> {
    List<Reaction> findByMessageId(UUID messageId);
    List<Reaction> findByUserId(UUID userId);
}
