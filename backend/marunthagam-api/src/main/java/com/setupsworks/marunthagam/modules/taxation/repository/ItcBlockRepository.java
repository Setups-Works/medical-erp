package com.setupsworks.marunthagam.modules.taxation.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.ItcBlock;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Purchases whose input tax credit is not taken (GST-10). Every query names the tenant. */
public interface ItcBlockRepository extends Repository<ItcBlock, ItcBlock.Key> {

    List<ItcBlock> findByTenantId(UUID tenantId);

    @Query(nativeQuery = true,
            value = "select count(*) from purchase_invoice where tenant_id = :tenantId and id = :invoiceId")
    long countPurchases(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    /** One step, so two people blocking the same purchase at once don't clash; the later reason stays. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into gst_itc_block (tenant_id, purchase_invoice_id, reason, created_by)
            values (:tenantId, :invoiceId, :reason, :by)
            on conflict (tenant_id, purchase_invoice_id) do update set reason = excluded.reason""")
    void put(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId, @Param("reason") String reason,
            @Param("by") UUID by);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ItcBlock b where b.tenantId = :tenantId and b.purchaseInvoiceId = :invoiceId")
    void remove(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);
}
