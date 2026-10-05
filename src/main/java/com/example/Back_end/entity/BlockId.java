package com.example.Back_end.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class BlockId implements Serializable {
    @Column(name = "blocker_id")
    private UUID blockerId;
    @Column(name = "blocked_id")
    private UUID blockedId;

    protected BlockId() {
    }

    public BlockId(UUID blockerId, UUID blockedId) {
        this.blockerId = blockerId;
        this.blockedId = blockedId;
    }

    public UUID getBlockerId() {
        return blockerId;
    }

    public UUID getBlockedId() {
        return blockedId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BlockId that && Objects.equals(blockerId, that.blockerId)
                && Objects.equals(blockedId, that.blockedId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(blockerId, blockedId);
    }
}
