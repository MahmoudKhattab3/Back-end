package com.example.Back_end.repository;

import com.example.Back_end.entity.MessageReceipt;
import com.example.Back_end.entity.MessageReceiptId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageReceiptRepository extends JpaRepository<MessageReceipt, MessageReceiptId> {
    List<MessageReceipt> findByUserId(UUID userId);
    List<MessageReceipt> findByMessageId(UUID messageId);
}
