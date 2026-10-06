package com.example.Back_end.repository;

import com.example.Back_end.entity.Contact;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactRepository extends JpaRepository<Contact, UUID> {
    boolean existsByOwnerIdAndContactUserId(UUID ownerId, UUID contactUserId);
    @EntityGraph(attributePaths = "contactUser")
    Page<Contact> findByOwnerId(UUID ownerId, Pageable pageable);
    @EntityGraph(attributePaths = "contactUser")
    Page<Contact> findByOwnerIdAndContactUserNameContainingIgnoreCaseOrOwnerIdAndNicknameContainingIgnoreCase(UUID ownerId, String name, UUID sameOwnerId, String nickname, Pageable pageable);
    @EntityGraph(attributePaths = "contactUser")
    Optional<Contact> findByIdAndOwnerId(UUID id, UUID ownerId);
    java.util.List<Contact> findByOwnerIdAndContactUserIdIn(UUID ownerId, java.util.Collection<UUID> contactUserIds);
}
