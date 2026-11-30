package com.ledgerlens.repository;

import com.ledgerlens.entity.AuditEvent;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    List<AuditEvent> findByEntityTypeAndEntityIdOrderByOccurredAtDesc(String entityType, Long entityId);

    List<AuditEvent> findByOccurredAtBetweenOrderByOccurredAtDesc(Instant start, Instant end);
}
