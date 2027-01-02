package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOffer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The lines of distributors' price lists. */
public interface SupplierOfferRepository extends JpaRepository<SupplierOffer, UUID> {

    String LINES = """
            select o.id as "id", o.line_no as "lineNo", o.supplier_code as "code", o.name as "name",
                   o.pack_label as "packLabel", o.manufacturer as "manufacturer", o.item_id as "itemId",
                   i.name as "itemName", o.matched_by as "matchedBy", o.rate as "rate",
                   o.discount_pct as "discountPct", o.scheme_buy as "schemeBuy", o.scheme_free as "schemeFree",
                   o.stock_qty as "stockQty", l.party_id as "supplierId", p.name as "supplierName", l.as_of as "asOf"
              from supplier_offer o
              join supplier_offer_list l on l.tenant_id = o.tenant_id and l.id = o.list_id
              join party p on p.tenant_id = l.tenant_id and p.id = l.party_id
              left join item i on i.tenant_id = o.tenant_id and i.id = o.item_id
             where o.tenant_id = :tenantId
            """;

    /** Still valid, from an active supplier, and not a medicine we stopped buying. */
    String LIVE = """
             and l.valid_to >= :today and p.is_active
             and (o.item_id is null or (i.is_active and i.discontinued_at is null))
            """;

    interface OfferRow {

        UUID getId();

        int getLineNo();

        String getCode();

        String getName();

        String getPackLabel();

        String getManufacturer();

        UUID getItemId();

        String getItemName();

        String getMatchedBy();

        BigDecimal getRate();

        BigDecimal getDiscountPct();

        BigDecimal getSchemeBuy();

        BigDecimal getSchemeFree();

        BigDecimal getStockQty();

        UUID getSupplierId();

        String getSupplierName();

        LocalDate getAsOf();
    }

    @Query(nativeQuery = true, value = LINES + """
             and l.party_id = :supplierId and (:unmatchedOnly = false or o.item_id is null)
             order by o.line_no offset :offset limit :size""")
    List<OfferRow> findLines(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("unmatchedOnly") boolean unmatchedOnly, @Param("offset") long offset, @Param("size") int size);

    @Query(nativeQuery = true, value = LINES + " and o.id = :id")
    Optional<OfferRow> findLine(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Optional<SupplierOffer> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Lines a person matched by hand, so a new list of the same supplier keeps the answer. */
    @Query(nativeQuery = true, value = LINES + " and o.list_id = :listId and o.matched_by = 'PERSON'")
    List<OfferRow> findMatchedByPerson(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId);

    /** Live offers whose name holds the pattern or whose code is the text. */
    @Query(nativeQuery = true, value = LINES + LIVE + """
             and (lower(o.name) like :pattern escape '!' or lower(o.supplier_code) = :code)
             order by lower(o.name), o.id limit :limit""")
    List<OfferRow> search(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern,
            @Param("code") String code, @Param("today") LocalDate today, @Param("limit") int limit);

    /** Every live offer of these medicines. */
    @Query(nativeQuery = true, value = LINES + LIVE + " and o.item_id in (:itemIds) order by lower(o.name), o.id")
    List<OfferRow> findLiveOfItems(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds,
            @Param("today") LocalDate today);

    @Query(nativeQuery = true, value = LINES + LIVE + " and o.id in (:ids)")
    List<OfferRow> findLive(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids,
            @Param("today") LocalDate today);

    @Modifying(flushAutomatically = true)
    @Query("delete from SupplierOffer o where o.tenantId = :tenantId and o.listId = :listId")
    void deleteLines(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId);

    /**
     * Gives each open line the one active medicine with the same name. Pack and manufacturer rule a medicine out only
     * when both sides name them; two medicines that fit leave the line for a person.
     */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update supplier_offer o set item_id = f.item_id, matched_by = 'NAME'
              from (select x.id, cast(min(cast(i.id as text)) as uuid) as item_id
                      from supplier_offer x
                      join item i on i.tenant_id = x.tenant_id and lower(btrim(i.name)) = lower(x.name)
                                 and i.is_active and i.discontinued_at is null
                                 and (x.pack_label is null or i.pack_label is null
                                      or lower(btrim(i.pack_label)) = lower(x.pack_label))
                      left join manufacturer m on m.tenant_id = i.tenant_id and m.id = i.manufacturer_id
                     where x.tenant_id = :tenantId and x.list_id = :listId and x.item_id is null
                       and (x.manufacturer is null or m.name is null or lower(btrim(m.name)) = lower(x.manufacturer))
                     group by x.id having count(*) = 1) f
             where o.tenant_id = :tenantId and o.id = f.id""")
    int matchByName(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update supplier_offer set item_id = :keepId, version = version + 1
             where tenant_id = :tenantId and item_id = :mergedId""")
    int repointItem(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);
}
