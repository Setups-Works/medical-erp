package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.SettlementDocument;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

/** What supplier payments and customer receipts are both asked. Every query names the tenant, on top of RLS. */
@NoRepositoryBean
public interface SettlementRepository<T extends SettlementDocument>
        extends JpaRepository<T, UUID>, JpaSpecificationExecutor<T> {

    /** A document that counts on the ledger. */
    interface Counted {

        UUID getId();

        UUID getPartyId();

        String getDocNo();

        LocalDate getDocDate();

        UUID getBranchId();

        BigDecimal getAmount();
    }

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    Optional<T> findByTenantIdAndId(UUID tenantId, UUID id);

    List<T> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    Optional<T> findByTenantIdAndCreatedByAndIdempotencyKey(UUID tenantId, UUID createdBy, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from #{#entityName} d where d.tenantId = :tenantId and d.id = :id")
    Optional<T> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Not reversed, oldest first; {@code countPending} false leaves out a post-dated cheque that is not cleared. */
    @Query("""
            select d.id as id, d.partyId as partyId, d.docNo as docNo, d.docDate as docDate, d.branchId as branchId,
                   d.amount as amount
              from #{#entityName} d
             where d.tenantId = :tenantId and d.partyId in :partyIds and d.status <> 'REVERSED'
               and (:countPending = true or d.status <> 'RECORDED' or d.postDated = false)
             order by d.docDate, d.id""")
    List<Counted> findCounted(@Param("tenantId") UUID tenantId, @Param("partyIds") Collection<UUID> partyIds,
            @Param("countPending") boolean countPending);
}
