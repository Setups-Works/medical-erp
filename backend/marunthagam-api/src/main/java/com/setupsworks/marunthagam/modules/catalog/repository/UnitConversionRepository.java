package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.UnitConversion;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Unit conversions (CAT-17). Every query names the tenant; row-level security is the safety net behind it. */
public interface UnitConversionRepository extends JpaRepository<UnitConversion, UUID> {

    /** All of them with both units, by the larger unit's name. */
    @Query("""
            select c from UnitConversion c join fetch c.fromUnit f join fetch c.toUnit
             where c.tenantId = :tenantId
             order by lower(f.name), c.id""")
    List<UnitConversion> findAllWithUnits(@Param("tenantId") UUID tenantId);

    /** Locks only the conversion, not its units, until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from UnitConversion c where c.tenantId = :tenantId and c.id = :id")
    Optional<UnitConversion> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select count(c) > 0 from UnitConversion c where c.tenantId = :tenantId and c.fromUnit.id = :fromUnitId")
    boolean fromTaken(@Param("tenantId") UUID tenantId, @Param("fromUnitId") UUID fromUnitId);
}
