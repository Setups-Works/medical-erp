package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The tenant's doctors. Every query names the tenant; row-level security is the safety net behind it. */
public interface DoctorRepository extends JpaRepository<Doctor, UUID>, JpaSpecificationExecutor<Doctor> {

    Optional<Doctor> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Doctor> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Doctor d where d.tenantId = :tenantId and d.id = :id")
    Optional<Doctor> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Compared as {@code ux_doctor_tenant_registration} does: case and spaces ignored. {@code exceptId}: the doctor being
     * changed, or a random id when adding.
     */
    @Query(nativeQuery = true, value = """
            select exists (select 1 from doctor where tenant_id = :tenantId and council_state = :councilState
                              and lower(regexp_replace(reg_no, '\\s', '', 'g'))
                                  = lower(regexp_replace(:regNo, '\\s', '', 'g'))
                              and id <> :exceptId)""")
    boolean registrationTaken(@Param("tenantId") UUID tenantId, @Param("regNo") String regNo,
            @Param("councilState") String councilState, @Param("exceptId") UUID exceptId);
}
