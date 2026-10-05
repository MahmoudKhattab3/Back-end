package com.example.Back_end.repository;

import com.example.Back_end.entity.Contact;
import com.example.Back_end.entity.ContactId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactRepository extends JpaRepository<Contact, ContactId> {
    List<Contact> findByOwnerId(UUID ownerId);
}
