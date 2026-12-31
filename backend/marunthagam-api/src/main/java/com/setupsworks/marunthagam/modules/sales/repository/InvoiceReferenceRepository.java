package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesPrintTemplate;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Facts other modules keep that an office invoice is made from, and the layouts it can be printed on. */
public interface InvoiceReferenceRepository extends Repository<SalesPrintTemplate, UUID> {

    /** The customer as billed: name, GSTIN, drug licence and usual discounts. */
    interface BuyerFacts {

        UUID getId();

        String getName();

        String getGstin();

        String getLicenceNo();

        BigDecimal getDiscountPct();

        BigDecimal getCashDiscountPct();

        BigDecimal getSpecialDiscountPct();
    }

    /** A medicine as copied onto a line. {@code gstRate} is null when its HSN has no rate today. */
    interface ItemFacts {

        UUID getId();

        String getName();

        String getHsnCode();

        String getManufacturerName();

        String getPackLabel();

        String getScheduleCode();

        BigDecimal getGstRate();
    }

    interface BatchFacts {

        UUID getId();

        UUID getItemId();

        String getStatus();

        String getBatchNo();

        LocalDate getExpiryDate();

        BigDecimal getMrp();

        BigDecimal getPtr();

        BigDecimal getStock();
    }

    /** {@code validTo}: the latest end date of the drug licences, null without any. */
    interface RetailerLicence {

        boolean getRetailer();

        LocalDate getValidTo();
    }

    /** The buyer and its salesman as the masters have them now. Any part may be null. */
    interface TradeBuyer {

        String getCode();

        String getAddress();

        String getPincode();

        String getPhone();

        String getLicences();

        UUID getSalesmanId();

        String getSalesmanName();

        String getSalesmanMobile();

        String getRouteName();
    }

    /** An active customer or retailer. */
    @Query(nativeQuery = true, value = """
            select p.id, p.name, p.gstin, p.discount_pct as "discountPct", p.cash_discount_pct as "cashDiscountPct",
                   p.special_discount_pct as "specialDiscountPct",
                   (select l.number from party_licence l where l.tenant_id = p.tenant_id and l.party_id = p.id and l.kind = 'DRUG'
                     order by l.valid_to desc limit 1) as "licenceNo"
              from party p
             where p.tenant_id = :tenantId and p.id = :id and p.party_type in ('CUSTOMER', 'RETAILER') and p.is_active""")
    Optional<BuyerFacts> findBuyer(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Whether it is a customer or retailer of the business (a supplier or doctor is not someone an invoice is made out to). */
    @Query(nativeQuery = true, value = """
            select count(*) > 0 from party
             where tenant_id = :tenantId and id = :id and party_type in ('CUSTOMER', 'RETAILER')""")
    boolean existsCustomer(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** An active medicine with the GST rate of its HSN on {@code on}. */
    @Query(nativeQuery = true, value = """
            select i.id, i.name, i.hsn_code as "hsnCode", m.name as "manufacturerName", left(i.pack_label, 100) as "packLabel",
                   i.schedule as "scheduleCode",
                   (select r.rate from hsn_tax h join tax_rate r on r.id = h.tax_rate_id and r.tenant_id = h.tenant_id
                     where h.tenant_id = i.tenant_id and h.hsn = i.hsn_code and h.valid_from <= :on
                       and (h.valid_to is null or h.valid_to >= :on)
                     order by h.valid_from desc limit 1) as "gstRate"
              from item i left join manufacturer m on m.id = i.manufacturer_id and m.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.id = :id and i.is_active""")
    Optional<ItemFacts> findItem(@Param("tenantId") UUID tenantId, @Param("id") UUID id, @Param("on") LocalDate on);

    @Query(nativeQuery = true, value = """
            select b.id, b.item_id as "itemId", b.status, b.batch_no as "batchNo", b.expiry_date as "expiryDate", b.mrp, b.ptr,
                   coalesce(s.qty, 0) as stock
              from batch b left join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
             where b.tenant_id = :tenantId and b.branch_id = :branchId and b.id = :id limit 1""")
    Optional<BatchFacts> findBatch(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("id") UUID id);

    /**
     * The seller's drug licence number printed on the bill (Rule 65(3), CMP-05): the branch's own, else the company's, preferring the kind
     * that matches the sale ({@code preferredKind}), then the one valid longest. The kinds are the tenancy module's {@code DRUG_*} licences.
     */
    @Query(nativeQuery = true, value = """
            select l.number from licence l join branch b on b.id = :branchId and b.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.kind like 'DRUG!_%' escape '!'
               and (l.branch_id = :branchId or (l.branch_id is null and l.company_id = b.company_id))
             order by (l.kind = :preferredKind) desc, (l.branch_id is not null) desc, l.valid_to desc nulls last limit 1""")
    Optional<String> findSellerLicence(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("preferredKind") String preferredKind);

    @Query(nativeQuery = true, value = """
            select p.party_type = 'RETAILER' as retailer,
                   (select max(l.valid_to) from party_licence l
                     where l.tenant_id = p.tenant_id and l.party_id = p.id and l.kind = 'DRUG') as "validTo"
              from party p where p.tenant_id = :tenantId and p.id = :id""")
    Optional<RetailerLicence> findRetailerLicence(@Param("tenantId") UUID tenantId, @Param("id") UUID partyId);

    /** The billing address first, else the oldest one; the drug licences still valid on {@code on}. */
    @Query(nativeQuery = true, value = """
            select p.code, a.address, a.pincode, p.phone, s.id as "salesmanId", s.name as "salesmanName", s.mobile as "salesmanMobile",
                   (select r.name from sales_route r where r.tenant_id = c.tenant_id and r.id = c.route_id) as "routeName",
                   (select left(string_agg(l.number, ', ' order by l.form, l.number), 300) from party_licence l
                     where l.tenant_id = p.tenant_id and l.party_id = p.id and l.kind = 'DRUG' and l.valid_to >= :on) as licences
              from party p
              left join lateral (select concat_ws(', ', x.line1, x.line2, x.city) as address, x.pincode from party_address x
                                  where x.tenant_id = p.tenant_id and x.party_id = p.id
                                  order by (x.address_type = 'BILLING') desc, x.created_at limit 1) a on true
              left join customer_sales_setup c on c.tenant_id = p.tenant_id and c.party_id = p.id
              left join salesman s on s.tenant_id = c.tenant_id and s.id = c.salesman_id
             where p.tenant_id = :tenantId and p.id = :id""")
    Optional<TradeBuyer> findTradeBuyer(@Param("tenantId") UUID tenantId, @Param("id") UUID partyId, @Param("on") LocalDate on);

    /** The GST rates the business has on {@code on}, for the columns of the GST table. */
    @Query(nativeQuery = true, value = """
            select distinct rate from tax_rate
             where tenant_id = :tenantId and valid_from <= :on and (valid_to is null or valid_to >= :on) order by rate""")
    List<BigDecimal> findGstRates(@Param("tenantId") UUID tenantId, @Param("on") LocalDate on);

    boolean existsByTenantIdAndCodeAndActiveTrue(UUID tenantId, String code);

    /** The rolls first, then A4, then the rest. */
    @Query("""
            select t from SalesPrintTemplate t where t.tenantId = :tenantId and t.active = true
             order by case t.code when 'THERMAL_2' then 1 when 'THERMAL_3' then 2 when 'A4' then 3 else 4 end""")
    List<SalesPrintTemplate> findTemplates(@Param("tenantId") UUID tenantId);
}
