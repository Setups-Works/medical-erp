package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.ScheduleXCopy;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Retained copies, and what was bought of Schedule X medicines (read-only joins on purchase, item and party tables). */
public interface ScheduleXCopyRepository extends JpaRepository<ScheduleXCopy, ScheduleXCopy.Key> {

    /** A captured Schedule X prescription; the file reference is null while no copy is recorded. */
    interface CopyRow {
        UUID getPrescriptionId();

        String getRxNumber();

        LocalDate getRxDate();

        String getInvoiceNumber();

        String getDoctorName();

        String getFileReference();

        LocalDate getRetainUntil();
    }

    interface ReceiptRow {
        LocalDate getDay();

        String getSupplier();

        String getInvoiceNumber();

        String getDrugName();

        String getBatchNo();

        BigDecimal getQuantity();
    }

    /** Prescriptions without a copy first, then the newest. */
    @Query(nativeQuery = true, value = """
            select p.id as prescriptionId, p.rx_number as rxNumber, p.rx_date as rxDate,
                   p.invoice_number_snapshot as invoiceNumber, p.doctor_name_snapshot as doctorName,
                   c.file_reference as fileReference, c.retain_until as retainUntil
              from prescription p
              left join schedule_x_copy c on c.tenant_id = p.tenant_id and c.prescription_id = p.id
             where p.tenant_id = :tenantId and upper(p.schedule_code) = 'X'
             order by (c.prescription_id is not null), p.rx_date desc nulls last limit 500""")
    List<CopyRow> copies(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select h.doc_date as day, s.name as supplier, h.supplier_invoice_no as invoiceNumber, i.name as drugName,
                   l.batch_no as batchNo, l.qty + coalesce(l.free_qty, 0) as quantity
              from purchase_line l
              join purchase_invoice h on h.id = l.invoice_id and h.tenant_id = l.tenant_id and h.status = 'POSTED'
              join item i on i.id = l.item_id and i.tenant_id = l.tenant_id and upper(i.schedule) = 'X'
              join party s on s.id = h.party_id and s.tenant_id = h.tenant_id
             where l.tenant_id = :tenantId order by h.doc_date desc limit 500""")
    List<ReceiptRow> receipts(@Param("tenantId") UUID tenantId);
}
