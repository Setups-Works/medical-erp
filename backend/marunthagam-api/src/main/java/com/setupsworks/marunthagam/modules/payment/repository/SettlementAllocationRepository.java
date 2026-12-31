package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.payment.domain.SettlementAllocation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

/** What the allocations of supplier payments and customer receipts are both asked. */
@NoRepositoryBean
public interface SettlementAllocationRepository<A extends SettlementAllocation> extends JpaRepository<A, UUID> {

    interface Allocated {

        UUID getDocumentId();

        BigDecimal getAmount();
    }

    interface Line extends Allocated {

        UUID getInvoiceId();
    }

    List<A> findByTenantIdAndDocumentIdOrderByCreatedAtAscIdAsc(UUID tenantId, UUID documentId);

    @Query("""
            select a.documentId as documentId, sum(a.amount) as amount from #{#entityName} a
             where a.tenantId = :tenantId and a.documentId in :documentIds group by a.documentId""")
    List<Allocated> sum(@Param("tenantId") UUID tenantId, @Param("documentIds") Collection<UUID> documentIds);

    /** The lines of every document of these parties that is not reversed. */
    List<Line> findLinesOfParties(UUID tenantId, Collection<UUID> partyIds);

    /** Allocated in all, per document; one without allocations is not in the map. */
    default Map<UUID, BigDecimal> totals(UUID tenantId, Collection<UUID> documentIds) {
        return documentIds.isEmpty() ? Map.of() : sum(tenantId, documentIds).stream()
                .collect(Collectors.toMap(Allocated::getDocumentId, Allocated::getAmount));
    }

    /** Document id to (invoice id to amount), for documents that are not reversed. */
    default Map<UUID, Map<UUID, BigDecimal>> byDocument(UUID tenantId, Collection<UUID> partyIds) {
        return findLinesOfParties(tenantId, partyIds).stream().collect(Collectors.groupingBy(Line::getDocumentId,
                Collectors.toMap(Line::getInvoiceId, Line::getAmount, BigDecimal::add, LinkedHashMap::new)));
    }
}
