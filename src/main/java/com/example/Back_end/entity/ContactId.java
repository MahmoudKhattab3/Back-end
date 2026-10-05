package com.example.Back_end.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class ContactId implements Serializable {
    @Column(name = "owner_id")
    private UUID ownerId;
    @Column(name = "contact_user_id")
    private UUID contactUserId;

    protected ContactId() {
    }

    public ContactId(UUID ownerId, UUID contactUserId) {
        this.ownerId = ownerId;
        this.contactUserId = contactUserId;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public UUID getContactUserId() {
        return contactUserId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ContactId that && Objects.equals(ownerId, that.ownerId)
                && Objects.equals(contactUserId, that.contactUserId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ownerId, contactUserId);
    }
}
