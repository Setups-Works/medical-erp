package com.setupsworks.marunthagam.modules.taxation.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.ImsAction;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** What the business said about supplier invoices (GST-14). Every query names the tenant. */
public interface ImsActionRepository extends Repository<ImsAction, ImsAction.Key> {

    List<ImsAction> findByTenantIdAndCompanyIdAndPeriod(UUID tenantId, UUID companyId, String period);

    /** One step, so two people answering at once don't clash; the later answer stays. Empty {@code remarks}: none. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into gst_ims_action (tenant_id, company_id, period, supplier_gstin, invoice_key, action, remarks,
                                        updated_by)
            values (:tenantId, :companyId, :period, :gstin, :invoiceKey, :action, nullif(:remarks, ''), :by)
            on conflict (tenant_id, company_id, period, supplier_gstin, invoice_key)
            do update set action = excluded.action, remarks = excluded.remarks, updated_at = now(),
                          updated_by = excluded.updated_by""")
    void put(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("period") String period,
            @Param("gstin") String gstin, @Param("invoiceKey") String invoiceKey, @Param("action") String action,
            @Param("remarks") String remarks, @Param("by") UUID by);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from ImsAction a
             where a.tenantId = :tenantId and a.companyId = :companyId and a.period = :period
               and a.supplierGstin = :gstin and a.invoiceKey = :invoiceKey""")
    void remove(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("period") String period,
            @Param("gstin") String gstin, @Param("invoiceKey") String invoiceKey);
}
