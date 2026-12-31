package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Unit;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Units (CAT-17). Every query names the tenant; row-level security is the safety net behind it. */
public interface UnitRepository extends JpaRepository<Unit, UUID>, JpaSpecificationExecutor<Unit> {

    Optional<Unit> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Unit u where u.tenantId = :tenantId and u.id = :id")
    Optional<Unit> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select u from Unit u where u.tenantId = :tenantId and u.active = true order by lower(u.name), u.id")
    List<Unit> findActive(@Param("tenantId") UUID tenantId, Limit limit);

    /** Codes are stored upper-case. {@code exceptId}: the unit being changed, or a random id when adding. */
    @Query("select count(u) > 0 from Unit u where u.tenantId = :tenantId and u.code = :code and u.id <> :exceptId")
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("code") String code, @Param("exceptId") UUID exceptId);

    @Query("select count(u) > 0 from Unit u where u.tenantId = :tenantId and u.nameKey = lower(:name) and u.id <> :exceptId")
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("exceptId") UUID exceptId);

    /** Units whose name (case and spacing ignored) or code is this text; an active one and a name match first. */
    @Query("""
            select u from Unit u
             where u.tenantId = :tenantId and (u.nameKey = lower(:text) or u.code = upper(:text))
             order by u.active desc, case when u.code = upper(:text) then 1 else 0 end, u.id""")
    List<Unit> findByNameOrCode(@Param("tenantId") UUID tenantId, @Param("text") String text);
}
