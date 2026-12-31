package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReplacementSupply;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** What was supplied against replacements. Every query names the tenant. */
public interface ReplacementSupplyRepository extends JpaRepository<ReplacementSupply, UUID> {

    @EntityGraph(attributePaths = { "line", "bill" })
    List<ReplacementSupply> findByTenantIdAndReplacementIdOrderByCreatedAtAscIdAsc(UUID tenantId, UUID replacementId);

    boolean existsByTenantIdAndReplacementId(UUID tenantId, UUID replacementId);
}
