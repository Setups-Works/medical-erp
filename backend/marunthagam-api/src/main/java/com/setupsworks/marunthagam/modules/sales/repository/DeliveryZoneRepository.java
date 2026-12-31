package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryZone;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryZoneRepository extends FleetRecordRepository<DeliveryZone> {

    interface ZonePincode {

        UUID getZoneId();

        String getPincode();
    }

    @Query(nativeQuery = true, value = """
            select zone_id as "zoneId", pincode from delivery_zone_pincode
             where tenant_id = :tenantId and branch_id = :branchId order by pincode""")
    List<ZonePincode> findPincodes(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    /** The area in use that has this PIN code. */
    @Query(nativeQuery = true, value = """
            select z.* from delivery_zone z join delivery_zone_pincode p on z.tenant_id = p.tenant_id and z.id = p.zone_id
             where p.tenant_id = :tenantId and p.branch_id = :branchId and p.pincode = :pincode and z.is_active""")
    Optional<DeliveryZone> findByPincode(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("pincode") String pincode);

    @Modifying
    @Query(nativeQuery = true, value = "delete from delivery_zone_pincode where tenant_id = :tenantId and zone_id = :zoneId")
    void removePincodes(@Param("tenantId") UUID tenantId, @Param("zoneId") UUID zoneId);

    /** 0 when another area of the branch already has the PIN code. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into delivery_zone_pincode (tenant_id, branch_id, pincode, zone_id)
            select tenant_id, branch_id, :pincode, id from delivery_zone where tenant_id = :tenantId and id = :zoneId
            on conflict (tenant_id, branch_id, pincode) do nothing""")
    int addPincode(@Param("tenantId") UUID tenantId, @Param("zoneId") UUID zoneId, @Param("pincode") String pincode);
}
