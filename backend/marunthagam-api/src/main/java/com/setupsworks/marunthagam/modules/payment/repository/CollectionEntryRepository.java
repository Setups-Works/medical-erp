package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionEntry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CollectionEntryRepository extends JpaRepository<CollectionEntry, UUID> {

    /** Collected on one sheet, or by one salesman. */
    interface Collected {

        UUID getId();

        BigDecimal getAmount();
    }

    Optional<CollectionEntry> findByTenantIdAndSheetIdAndId(UUID tenantId, UUID sheetId, UUID id);

    List<CollectionEntry> findByTenantIdAndSheetIdOrderByCollectedOnAscCreatedAtAscIdAsc(UUID tenantId, UUID sheetId);

    @Query("""
            select e.sheetId as id, sum(e.amount) as amount from CollectionEntry e
             where e.tenantId = :tenantId and e.sheetId in :sheetIds group by e.sheetId""")
    List<Collected> sumBySheet(@Param("tenantId") UUID tenantId, @Param("sheetIds") Collection<UUID> sheetIds);

    /** For sheets dated in the range; cancelled sheets are left out. */
    @Query("""
            select s.salesmanId as id, sum(e.amount) as amount
              from CollectionEntry e join CollectionSheet s on s.id = e.sheetId and s.tenantId = e.tenantId
             where e.tenantId = :tenantId and s.status <> 'CANCELLED' and s.sheetDate between :from and :to
             group by s.salesmanId""")
    List<Collected> sumBySalesman(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
