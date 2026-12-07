package com.example.Back_end.repository;

import com.example.Back_end.entity.OutboxEvent;
import com.example.Back_end.enums.OutboxStatus;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    List<OutboxEvent> findByStatusOrderByIdAsc(OutboxStatus status, Pageable pageable);

    @Query(value = "select * from outbox_events where status = 'NEW' "
            + "and (next_attempt_at is null or next_attempt_at <= :now) "
            + "order by id limit :batchSize for update skip locked",
            nativeQuery = true)
    List<OutboxEvent> lockNextNewBatch(@Param("now") java.time.OffsetDateTime now,
            @Param("batchSize") int batchSize);

    long countByStatus(OutboxStatus status);

    @Modifying
    @Transactional
    @Query(value = "delete from outbox_events where id in "
            + "(select id from outbox_events where status = 'PUBLISHED' and created_at < :cutoff "
            + "order by id limit :batchSize)", nativeQuery = true)
    int deletePublishedBefore(@Param("cutoff") java.time.OffsetDateTime cutoff,
            @Param("batchSize") int batchSize);
}
