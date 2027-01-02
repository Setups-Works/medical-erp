package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOfferList;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Distributors' price lists. */
public interface SupplierOfferListRepository extends JpaRepository<SupplierOfferList, UUID> {

    String LISTS = """
            select l.id as "id", l.party_id as "supplierId", p.name as "supplierName", l.as_of as "asOf",
                   l.valid_to as "validTo", l.file_name as "fileName", cast(l.columns as text) as "columnsJson",
                   (select count(*) from supplier_offer o where o.tenant_id = l.tenant_id and o.list_id = l.id)
                       as "lineCount",
                   (select count(*) from supplier_offer o where o.tenant_id = l.tenant_id and o.list_id = l.id
                       and o.item_id is null) as "unmatched",
                   l.updated_at as "updatedAt", l.version as "version"
              from supplier_offer_list l join party p on p.tenant_id = l.tenant_id and p.id = l.party_id
             where l.tenant_id = :tenantId
            """;

    /** A list with its supplier's name and how many of its lines are still unmatched. */
    interface ListRow {

        UUID getId();

        UUID getSupplierId();

        String getSupplierName();

        LocalDate getAsOf();

        LocalDate getValidTo();

        String getFileName();

        String getColumnsJson();

        int getLineCount();

        int getUnmatched();

        Instant getUpdatedAt();

        long getVersion();
    }

    @Query(nativeQuery = true, value = LISTS + " order by lower(p.name), l.id")
    List<ListRow> findRows(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = LISTS + " and l.party_id = :supplierId")
    Optional<ListRow> findRow(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    /** Locks the supplier's list until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SupplierOfferList l where l.tenantId = :tenantId and l.supplierId = :supplierId")
    Optional<SupplierOfferList> findForUpdate(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    long countByTenantIdAndSupplierId(UUID tenantId, UUID supplierId);

    /** A merged supplier's list, unless the survivor has its own. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update supplier_offer_list l set party_id = :keepId, version = version + 1
             where l.tenant_id = :tenantId and l.party_id = :mergedId and not exists (select 1 from supplier_offer_list k
                    where k.tenant_id = l.tenant_id and k.party_id = :keepId)""")
    int repointSupplier(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId,
            @Param("mergedId") UUID mergedId);
}
