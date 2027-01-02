package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesPrintLog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The paper copies of an invoice (DOC-04). */
public interface SalesPrintLogRepository extends JpaRepository<SalesPrintLog, UUID> {

    interface PrintedCopy {

        int getCopyNo();

        String getTemplate();

        UUID getPrintedBy();

        String getPrintedByName();

        Instant getPrintedAt();
    }

    String COPIES = """
            select l.copy_no as "copyNo", l.template, l.printed_by as "printedBy", l.printed_at as "printedAt",
                   (select u.full_name from app_user u where u.id = l.printed_by and u.tenant_id = l.tenant_id) as "printedByName"
              from sales_print_log l where l.tenant_id = :tenantId\s""";

    @Query("select coalesce(max(l.copyNo), 0) from SalesPrintLog l where l.tenantId = :tenantId and l.invoiceId = :invoiceId")
    int findLastCopyNo(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    @Query(nativeQuery = true, value = COPIES + "and l.printed_by = :userId and l.idempotency_key = :key")
    Optional<PrintedCopy> findByKey(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("key") UUID key);

    @Query(nativeQuery = true, value = COPIES + "and l.invoice_id = :invoiceId and l.copy_no = :copyNo")
    Optional<PrintedCopy> findCopy(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId, @Param("copyNo") int copyNo);

    /** Newest first. */
    @Query(nativeQuery = true, value = COPIES + "and l.invoice_id = :invoiceId order by l.copy_no desc limit :limit")
    List<PrintedCopy> findLatest(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId, @Param("limit") int limit);
}
