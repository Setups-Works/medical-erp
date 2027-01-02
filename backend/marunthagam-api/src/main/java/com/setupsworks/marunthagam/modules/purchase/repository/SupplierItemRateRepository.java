package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.SupplierItemRate;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Agreed rates, and the price list built on them: every medicine with an agreed rate or a posted purchase from the
 * supplier. The last rate is the latest posted purchase line, never stored.
 */
public interface SupplierItemRateRepository extends JpaRepository<SupplierItemRate, UUID> {

    interface PriceRow {

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getAgreedRate();

        Long getRateVersion();

        Instant getRateUpdatedAt();

        BigDecimal getLastRate();

        LocalDate getLastDate();

        String getLastDocNo();
    }

    String LAST = """
            with last as (
              select distinct on (l.item_id) l.item_id, l.rate, i.doc_date, i.doc_no
                from purchase_line l
                join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
               where l.tenant_id = :tenantId and i.party_id = :supplierId and i.status = 'POSTED'
               order by l.item_id, i.doc_date desc, i.posted_at desc, i.id desc, l.line_no desc)
            """;
    String COLUMNS = """
            select m.id as "itemId", m.code as "itemCode", m.name as "itemName", r.agreed_rate as "agreedRate",
                   r.version as "rateVersion", r.updated_at as "rateUpdatedAt", la.rate as "lastRate",
                   la.doc_date as "lastDate", la.doc_no as "lastDocNo"
            """;
    String FROM = """
              from item m
              left join supplier_item_rate r on r.tenant_id = m.tenant_id and r.item_id = m.id
                                            and r.party_id = :supplierId
              left join last la on la.item_id = m.id
             where m.tenant_id = :tenantId and (r.id is not null or la.item_id is not null)
            """;
    String SEARCH = " and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!') ";

    @Query(nativeQuery = true, value = LAST + "select count(*) " + FROM + SEARCH)
    long countPrices(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("pattern") String pattern);

    /** By medicine name; ties by id so pages never overlap. */
    @Query(nativeQuery = true, value = LAST + COLUMNS + FROM + SEARCH
            + " order by lower(m.name), m.id offset :offset limit :size")
    List<PriceRow> findPrices(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("pattern") String pattern, @Param("offset") long offset, @Param("size") int size);

    @Query(nativeQuery = true, value = LAST + COLUMNS + FROM + " and m.id = :itemId")
    Optional<PriceRow> findPrice(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("itemId") UUID itemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from SupplierItemRate r
             where r.tenantId = :tenantId and r.supplierId = :supplierId and r.itemId = :itemId""")
    Optional<SupplierItemRate> findForUpdate(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("itemId") UUID itemId);

    interface ItemSource {

        UUID getItemId();

        UUID getSupplierId();

        String getSupplierName();

        BigDecimal getRate();
    }

    /**
     * Where to order each medicine: the active supplier of the last posted purchase invoice, else of the latest agreed
     * rate. The rate is that supplier's agreed rate when there is one, else what was last paid.
     */
    @Query(nativeQuery = true, value = """
            with bought as (
                select distinct on (l.item_id) l.item_id, i.party_id, l.rate
                  from purchase_line l
                  join purchase_invoice i on i.tenant_id = l.tenant_id and i.id = l.invoice_id
                 where l.tenant_id = :tenantId and l.item_id in (:ids) and i.status = 'POSTED'
                 order by l.item_id, i.doc_date desc, i.id desc
            ), agreed as (
                select distinct on (item_id) item_id, party_id from supplier_item_rate
                 where tenant_id = :tenantId and item_id in (:ids)
                 order by item_id, updated_at desc, id desc
            ), chosen as (
                select coalesce(b.item_id, a.item_id) as item_id, coalesce(b.party_id, a.party_id) as party_id,
                       b.rate as paid
                  from bought b full join agreed a on a.item_id = b.item_id
            )
            select c.item_id as "itemId", p.id as "supplierId", p.name as "supplierName",
                   coalesce(r.agreed_rate, c.paid) as "rate"
              from chosen c
              join party p on p.tenant_id = :tenantId and p.id = c.party_id and p.is_active
              left join supplier_item_rate r
                     on r.tenant_id = :tenantId and r.party_id = c.party_id and r.item_id = c.item_id""")
    List<ItemSource> findSources(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);
}
