package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAttachment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Sealed attachments. Lists read the facts only; the file itself is loaded for one download at a time. */
public interface PrescriptionAttachmentRepository extends JpaRepository<PrescriptionAttachment, UUID> {

    interface Facts {

        UUID getId();

        String getOriginalName();

        String getContentType();

        long getSizeBytes();

        String getSha256();

        Instant getCreatedAt();
    }

    List<Facts> findFactsByTenantIdAndPrescriptionIdOrderByCreatedAtAscIdAsc(UUID tenantId, UUID prescriptionId);

    Optional<PrescriptionAttachment> findByTenantIdAndPrescriptionIdAndId(UUID tenantId, UUID prescriptionId, UUID id);

    interface Tally {

        UUID getPrescriptionId();

        long getAttachments();
    }

    /** One row per prescription that has any. */
    @Query("""
            select a.prescriptionId as prescriptionId, count(a) as attachments from PrescriptionAttachment a
             where a.tenantId = :tenantId and a.prescriptionId in :prescriptionIds group by a.prescriptionId""")
    List<Tally> tallies(@Param("tenantId") UUID tenantId, @Param("prescriptionIds") Collection<UUID> prescriptionIds);
}
