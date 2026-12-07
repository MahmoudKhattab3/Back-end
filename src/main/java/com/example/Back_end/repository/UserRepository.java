package com.example.Back_end.repository;

import com.example.Back_end.entity.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);
    Optional<User> findByPhone(String phone);

    @Modifying
    @Transactional
    @Query("update User u set u.lastSeenAt = :lastSeenAt where u.id = :userId")
    int updateLastSeenAt(@Param("userId") UUID userId, @Param("lastSeenAt") java.time.OffsetDateTime lastSeenAt);
}
