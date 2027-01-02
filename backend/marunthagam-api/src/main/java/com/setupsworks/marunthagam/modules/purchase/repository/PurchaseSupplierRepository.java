package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** Suppliers as purchase shows them, read only. */
public interface PurchaseSupplierRepository extends Repository<PurchaseSupplier, UUID> {

    /** {@code chargesTax}: whether they may collect GST, by registration type, else by having a GSTIN. */
    interface TaxFacts {

        UUID getId();

        String getName();

        String getGstin();

        String getStateCode();

        boolean getActive();

        boolean getChargesTax();
    }

    /** What the GST portal last said about a party (PTY-15). */
    interface GstStatus {

        String getStatus();

        String getCheckedOn();
    }

    Optional<PurchaseSupplier> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query(nativeQuery = true, value = """
            select p.id as "id", p.name as "name", p.gstin as "gstin", p.state_code as "stateCode",
                   p.is_active as "active", coalesce(t.can_charge_tax, p.gstin is not null) as "chargesTax"
              from party p
              left join party_registration_type t on t.code = p.registration_type
             where p.tenant_id = :tenantId and p.id = :id and p.party_type = 'SUPPLIER'""")
    Optional<TaxFacts> findTaxFacts(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Empty when it was never checked. */
    @Query(nativeQuery = true, value = """
            select gst_status as "status", cast(cast(gst_checked_at as date) as text) as "checkedOn"
              from party where tenant_id = :tenantId and id = :id and gst_status is not null""")
    Optional<GstStatus> findGstStatus(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
