package com.printflow.assistant.domain;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditRepository extends JpaRepository<AuditEntry, UUID> {
    java.util.List<AuditEntry> findTop50ByOrderByAtDesc();
}
