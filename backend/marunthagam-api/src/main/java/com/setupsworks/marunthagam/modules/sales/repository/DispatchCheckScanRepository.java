package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckScan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DispatchCheckScanRepository extends JpaRepository<DispatchCheckScan, UUID> {

    interface ScanRow {

        UUID getId();

        UUID getItemId();

        String getItemCode();

        String getItemName();

        String getBatchNo();

        BigDecimal getQty();

        UUID getScannedBy();

        String getScannedByName();

        Instant getScannedAt();
    }

    interface ScannedItem {

        UUID getId();

        String getName();
    }

    @Query(nativeQuery = true, value = """
            select s.id, s.item_id as "itemId", i.code as "itemCode", i.name as "itemName", s.batch_no as "batchNo", s.qty,
                   s.scanned_by as "scannedBy", u.full_name as "scannedByName", s.scanned_at as "scannedAt"
              from dispatch_check_scan s
              join item i on i.id = s.item_id and i.tenant_id = s.tenant_id
              left join app_user u on u.id = s.scanned_by
             where s.tenant_id = :tenantId and s.check_id = :checkId order by s.scanned_at, s.id""")
    List<ScanRow> findRows(@Param("tenantId") UUID tenantId, @Param("checkId") UUID checkId);

    @Modifying
    @Query("delete from DispatchCheckScan s where s.tenantId = :tenantId and s.id = :id")
    void remove(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** A medicine found by one of its barcodes, or by its own code (a scanner may read either). */
    @Query(nativeQuery = true, value = """
            select i.id, i.name from item i
             where i.tenant_id = :tenantId
               and (i.code = :code or exists (select 1 from barcode b where b.tenant_id = i.tenant_id
                                                and b.item_id = i.id and b.code = :code))
             limit 1""")
    Optional<ScannedItem> findItem(@Param("tenantId") UUID tenantId, @Param("code") String code);

    /** Does the branch hold a batch of this medicine with this number? A typo is caught before it is saved. */
    @Query(nativeQuery = true, value = """
            select exists (select 1 from batch where tenant_id = :tenantId and branch_id = :branchId
                              and item_id = :itemId and upper(batch_no) = upper(:batchNo))""")
    boolean batchExists(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("itemId") UUID itemId,
            @Param("batchNo") String batchNo);
}
