package com.printflow.production.platform.outbox;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {
    /** SKIP LOCKED: several instances of the service can run the relay without delivering the same event twice at once. */
    @Query(value = "select * from outbox_events where status = 'PENDING' and next_attempt_at <= now() order by created_at limit 20 for update skip locked", nativeQuery = true)
    List<OutboxEvent> lockDue();
    long countByStatus(String status);
    boolean existsByDedupKeyAndStatusNot(String dedupKey, String status);
    List<OutboxEvent> findTop50ByOrderByCreatedAtDesc();
}
