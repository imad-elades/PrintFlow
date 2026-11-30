package com.printflow.assistant.domain;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlmProviderRepository extends JpaRepository<LlmProvider, UUID> {
    Optional<LlmProvider> findFirstByIsDefaultTrueAndEnabledTrue();
    Optional<LlmProvider> findFirstByEnabledTrueOrderByCreatedAtAsc();
    boolean existsByNameIgnoreCase(String name);
    List<LlmProvider> findAllByOrderByNameAsc();
}
