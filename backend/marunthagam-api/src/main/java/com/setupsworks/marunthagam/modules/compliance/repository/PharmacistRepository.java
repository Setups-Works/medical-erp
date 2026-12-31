package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.Pharmacist;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The tenant's pharmacists. Every query names the tenant; row-level security is the safety net behind it. */
public interface PharmacistRepository extends JpaRepository<Pharmacist, UUID>, JpaSpecificationExecutor<Pharmacist> {

    interface Counts {
        long getActive();

        long getInactive();

        long getExpiring();

        long getExpired();
    }

    Optional<Pharmacist> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Pharmacist d where d.tenantId = :tenantId and d.id = :id")
    Optional<Pharmacist> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Compared as {@code ux_pharmacist_tenant_registration} does: case and spaces ignored. {@code exceptId}: the pharmacist being
     * changed, or a random id when adding.
     */
    @Query(nativeQuery = true, value = """
            select exists (select 1 from pharmacist where tenant_id = :tenantId and council_state = :councilState
                              and lower(regexp_replace(reg_no, '\\s', '', 'g'))
                                  = lower(regexp_replace(:regNo, '\\s', '', 'g'))
                              and id <> :exceptId)""")
    boolean registrationTaken(@Param("tenantId") UUID tenantId, @Param("regNo") String regNo,
            @Param("councilState") String councilState, @Param("exceptId") UUID exceptId);

    /** One login is one pharmacist. */
    @Query("""
            select count(d) > 0 from Pharmacist d
             where d.tenantId = :tenantId and d.details.userId = :userId and d.id <> :exceptId""")
    boolean loginTaken(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("exceptId") UUID exceptId);

    /**
     * Counts under the list's search and branch filter, whatever the status. {@code q} is a LIKE pattern; with
     * {@code everyBranch} the {@code branchId} is not looked at.
     */
    @Query("""
            select count(case when d.details.active = true then 1 end) as active,
                   count(case when d.details.active = false then 1 end) as inactive,
                   count(case when d.details.active = true and d.details.validUntil >= :today
                               and d.details.validUntil <= :soon then 1 end) as expiring,
                   count(case when d.details.active = true and d.details.validUntil < :today then 1 end) as expired
              from Pharmacist d
             where d.tenantId = :tenantId
               and (lower(d.details.name) like :q escape '!' or lower(d.details.regNo) like :q escape '!')
               and (:everyBranch = true or d.details.branchId = :branchId or d.details.branchId is null)""")
    Counts counts(@Param("tenantId") UUID tenantId, @Param("q") String q, @Param("everyBranch") boolean everyBranch,
            @Param("branchId") UUID branchId, @Param("today") LocalDate today, @Param("soon") LocalDate soon);
}
