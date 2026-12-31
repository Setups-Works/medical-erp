package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.DataDeletionRequest;
import com.setupsworks.marunthagam.modules.compliance.domain.DeletionStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Patients' deletion requests. The customer's name is a read-only join on the party module's table. */
public interface DataDeletionRequestRepository extends JpaRepository<DataDeletionRequest, UUID> {

    interface RequestRow {
        UUID getId();

        UUID getCustomerId();

        String getCustomerName();

        LocalDate getRequestedOn();

        String getNote();

        String getStatus();

        String getDecisionNote();
    }

    /** Open requests first, then the newest. */
    @Query(nativeQuery = true, value = """
            select d.id as id, d.customer_id as customerId, c.name as customerName, d.requested_on as requestedOn,
                   d.note as note, d.status as status, d.decision_note as decisionNote
              from data_deletion_request d
              join party c on c.tenant_id = d.tenant_id and c.id = d.customer_id
             where d.tenant_id = :tenantId
             order by (d.status = 'OPEN') desc, d.requested_on desc, d.id desc
             limit 200""")
    List<RequestRow> latest(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select exists (select 1 from party where tenant_id = :tenantId and id = :customerId
                              and party_type = 'CUSTOMER')""")
    boolean customerExists(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);

    boolean existsByTenantIdAndCustomerIdAndStatus(UUID tenantId, UUID customerId, DeletionStatus status);

    /** Locks the open request until the transaction ends, so it is decided once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select d from DataDeletionRequest d
             where d.tenantId = :tenantId and d.id = :id and d.status = DeletionStatus.OPEN""")
    Optional<DataDeletionRequest> findOpenForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
