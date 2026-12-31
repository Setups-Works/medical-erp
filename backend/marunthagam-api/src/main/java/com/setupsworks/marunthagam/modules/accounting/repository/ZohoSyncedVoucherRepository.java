package com.setupsworks.marunthagam.modules.accounting.repository;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.ZohoSyncedVoucher;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

public interface ZohoSyncedVoucherRepository extends Repository<ZohoSyncedVoucher, ZohoSyncedVoucher.Key> {

    long countByKeyTenantId(UUID tenantId);

    /** Two syncs at once may both have sent it: the first record stays. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into zoho_synced_voucher (tenant_id, voucher_id, zoho_journal_id, synced_at)
            values (:tenantId, :voucherId, :journalId, :now) on conflict do nothing""")
    void add(@Param("tenantId") UUID tenantId, @Param("voucherId") UUID voucherId,
            @Param("journalId") String journalId, @Param("now") Instant now);
}
