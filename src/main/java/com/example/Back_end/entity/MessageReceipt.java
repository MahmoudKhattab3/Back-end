package com.example.Back_end.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "message_receipts", indexes = {
        @Index(name = "idx_receipts_user_status_message", columnList = "user_id,status,message_id"),
        @Index(name = "idx_receipts_status_last_attempt", columnList = "status,last_attempt_at")
})
public class MessageReceipt {
    @EmbeddedId
    private MessageReceiptId id;
    @MapsId("messageId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id")
    private Message message;
    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;
    @Column(name = "delivered_at")
    private OffsetDateTime deliveredAt;
    @Column(name = "read_at")
    private OffsetDateTime readAt;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    @ColumnDefault("'PENDING'")
    private com.example.Back_end.enums.MessageStatus status = com.example.Back_end.enums.MessageStatus.PENDING;
    @Column(name = "delivery_attempts", nullable = false)
    @ColumnDefault("0")
    private int deliveryAttempts;
    @Column(name = "last_attempt_at")
    private OffsetDateTime lastAttemptAt;

    public MessageReceipt() {
    }

    public MessageReceiptId getId() {
        return id;
    }

    public void setId(MessageReceiptId id) {
        this.id = id;
    }

    public Message getMessage() {
        return message;
    }

    public void setMessage(Message message) {
        this.message = message;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public OffsetDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(OffsetDateTime deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public OffsetDateTime getReadAt() {
        return readAt;
    }

    public void setReadAt(OffsetDateTime readAt) {
        this.readAt = readAt;
    }

    public com.example.Back_end.enums.MessageStatus getStatus() {
        return status;
    }

    public void setStatus(com.example.Back_end.enums.MessageStatus status) {
        this.status = status;
    }

    public int getDeliveryAttempts() {
        return deliveryAttempts;
    }

    public void setDeliveryAttempts(int deliveryAttempts) {
        this.deliveryAttempts = deliveryAttempts;
    }

    public OffsetDateTime getLastAttemptAt() {
        return lastAttemptAt;
    }

    public void setLastAttemptAt(OffsetDateTime lastAttemptAt) {
        this.lastAttemptAt = lastAttemptAt;
    }
}
