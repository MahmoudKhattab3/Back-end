package com.example.Back_end.repository;

import com.example.Back_end.entity.Attachment;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {
    List<Attachment> findByMessageId(UUID messageId);

    @Modifying
    @Transactional
    @Query("delete from Attachment a where a.message.id in :messageIds")
    int deleteByMessageIds(@Param("messageIds") List<UUID> messageIds);
}
