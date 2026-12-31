package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The prescription vault. Every query names the tenant; row-level security is the safety net behind it. */
public interface PrescriptionRepository
        extends JpaRepository<Prescription, UUID>, JpaSpecificationExecutor<Prescription> {

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the check that follows. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prescription p where p.tenantId = :tenantId and p.id = :id")
    Optional<Prescription> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** What the billing gate needs. Not the entity: a sale later locks and links it, and must then see the newest row. */
    interface GateFacts {

        UUID getBranchId();

        UUID getInvoiceId();

        LocalDate getRxDate();
    }

    Optional<GateFacts> findGateFactsByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Prescription> findByTenantIdAndId(UUID tenantId, UUID id);

    /** The record already captured for this sale and schedule: the replay check of the sale-posting recorder. */
    Optional<Prescription> findFirstByTenantIdAndInvoiceIdAndScheduleCodeOrderByCreatedAtAscIdAsc(UUID tenantId,
            UUID invoiceId, String scheduleCode);

    interface DoctorTally {

        UUID getDoctorId();

        String getDoctorName();

        long getPrescriptions();
    }

    /** Prescribers named on the prescriptions of these sales, most prescriptions first. */
    @Query("""
            select p.doctorId as doctorId, max(p.doctorName) as doctorName, count(p) as prescriptions
              from Prescription p
             where p.tenantId = :tenantId and p.invoiceId in :invoiceIds and p.branchId in :branchIds
               and p.doctorId is not null
             group by p.doctorId
             order by count(p) desc, max(p.doctorName), p.doctorId""")
    List<DoctorTally> doctorTallies(@Param("tenantId") UUID tenantId, @Param("invoiceIds") Collection<UUID> invoiceIds,
            @Param("branchIds") Collection<UUID> branchIds);
}
