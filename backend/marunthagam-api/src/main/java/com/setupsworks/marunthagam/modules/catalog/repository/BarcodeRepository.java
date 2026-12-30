package com.setupsworks.marunthagam.modules.catalog.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Barcode;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Barcodes (CAT-04). Every query names the tenant; row-level security is the safety net behind it. */
public interface BarcodeRepository extends JpaRepository<Barcode, UUID>, JpaSpecificationExecutor<Barcode> {

    /** One medicine's barcodes with the medicine, oldest first. */
    @Query("""
            select b from Barcode b join fetch b.item i
             where b.tenantId = :tenantId and i.id = :itemId
             order by b.createdAt, b.id""")
    List<Barcode> findOfItem(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId);

    @Query("select count(b) from Barcode b where b.tenantId = :tenantId and b.item.id = :itemId")
    long countOfItem(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId);

    @Query("""
            select b from Barcode b join fetch b.item i
             where b.tenantId = :tenantId and i.id = :itemId and b.id = :id""")
    Optional<Barcode> findOfItem(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId, @Param("id") UUID id);

    /** The barcode with this code (ignoring case) and its medicine. */
    @Query("""
            select b from Barcode b join fetch b.item
             where b.tenantId = :tenantId and lower(b.code) = lower(:code)""")
    Optional<Barcode> findByCode(@Param("tenantId") UUID tenantId, @Param("code") String code);

    /** The active medicines these barcodes (lower case) belong to. */
    @Query("""
            select distinct i.id from Barcode b join b.item i
             where b.tenantId = :tenantId and i.active = true and lower(b.code) in :codes""")
    List<UUID> findActiveItemIds(@Param("tenantId") UUID tenantId, @Param("codes") Collection<String> codes);

    /** The barcodes of these medicines except the business's own labels, oldest first. */
    @Query("""
            select b from Barcode b
             where b.tenantId = :tenantId and b.item.id in :itemIds and b.kind <> :ownLabel
             order by b.createdAt, b.id""")
    List<Barcode> findPrintedByMakers(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds,
            @Param("ownLabel") String ownLabel);

    @Query("select count(b) > 0 from Barcode b where b.tenantId = :tenantId and lower(b.code) = lower(:code)")
    boolean codeInUse(@Param("tenantId") UUID tenantId, @Param("code") String code);

    /**
     * The next number for the business's own barcodes. PostgreSQL's own SQL because it is one atomic step, also for the
     * very first number, so two people never get the same one.
     */
    @Query(nativeQuery = true, value = """
            insert into barcode_counter (tenant_id, last_value, updated_at) values (:tenantId, 1, :now)
            on conflict (tenant_id) do update set last_value = barcode_counter.last_value + 1,
                                                  updated_at = excluded.updated_at
            returning last_value""")
    long nextInternalNumber(@Param("tenantId") UUID tenantId, @Param("now") Instant now);
}
