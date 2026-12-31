package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockist;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubStockistRepository extends JpaRepository<SubStockist, UUID> {

    /** One medicine across the arrangement, quantities including free goods. */
    interface Holding {

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getSupplied();

        BigDecimal getReturned();

        BigDecimal getSold();

        default BigDecimal getHeld() {
            return getSupplied().subtract(getReturned()).subtract(getSold());
        }
    }

    interface Supply {

        UUID getInvoiceId();

        String getDocNo();

        LocalDate getDocDate();

        BigDecimal getTaxable();

        BigDecimal getTotal();
    }

    interface Claim {

        UUID getId();

        String getDocNo();

        LocalDate getDocDate();

        String getType();

        String getStatus();

        BigDecimal getClaimed();

        String getCreditNoteNo();

        BigDecimal getCredited();
    }

    /** The customer claims of a period. */
    interface ClaimFigures {

        long getResolved();

        BigDecimal getCredited();

        long getOpen();
    }

    String SUPPLIES = """
             from sales_invoice where tenant_id = :tenantId and party_id = :partyId and status = 'POSTED'
              and sale_type = 'WHOLESALE' and doc_date >= :since""";

    /** {@code pattern}: "%" finds all. */
    @EntityGraph(attributePaths = "party")
    @Query("""
            select s from SubStockist s where s.tenantId = :tenantId and s.active in :states
               and (lower(s.party.name) like :pattern escape '!' or lower(s.territory) like :pattern escape '!')
             order by lower(s.party.name), s.id""")
    Page<SubStockist> search(@Param("tenantId") UUID tenantId, @Param("states") Collection<Boolean> states,
            @Param("pattern") String pattern, Pageable at);

    @EntityGraph(attributePaths = "party")
    Optional<SubStockist> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Holds the arrangement until the transaction ends, so two writes can't both pass the same check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SubStockist s where s.tenantId = :tenantId and s.id = :id")
    Optional<SubStockist> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Posted wholesale bills to them less posted returns from them (both from the start date) less their posted
     * secondary sales. A medicine merged into another counts as the one that stayed.
     */
    @Query(nativeQuery = true, value = """
            with m as (
                select l.item_id, l.qty + l.free_qty as supplied, 0 as returned, 0 as sold
                  from sales_invoice d join sales_line l on l.invoice_id = d.id and l.tenant_id = d.tenant_id
                 where d.tenant_id = :tenantId and d.party_id = :partyId and d.status = 'POSTED' and d.sale_type = 'WHOLESALE' and d.doc_date >= :since
                union all
                select l.item_id, 0, l.qty, 0
                  from sales_return d join sales_return_line l on l.return_id = d.id and l.tenant_id = d.tenant_id
                 where d.tenant_id = :tenantId and d.party_id = :partyId and d.status = 'POSTED' and d.return_date >= :since
                union all
                select l.item_id, 0, 0, l.qty + l.free_qty
                  from sub_stockist_sale d join sub_stockist_sale_line l on l.sale_id = d.id and l.tenant_id = d.tenant_id
                 where d.tenant_id = :tenantId and d.sub_stockist_id = :id and d.status = 'POSTED'
            )
            select k.id as "itemId", k.code as "itemCode", k.name as "itemName", sum(m.supplied) as supplied, sum(m.returned) as returned, sum(m.sold) as sold
              from m
              join item i on i.id = m.item_id and i.tenant_id = :tenantId
              join item k on k.id = coalesce(i.merged_into_id, i.id) and k.tenant_id = :tenantId
             group by k.id, k.code, k.name order by lower(k.name), k.id""")
    List<Holding> findHoldings(@Param("tenantId") UUID tenantId, @Param("id") UUID id, @Param("partyId") UUID partyId,
            @Param("since") LocalDate since);

    @Query(nativeQuery = true, countQuery = "select count(*)" + SUPPLIES, value = """
            select id as "invoiceId", doc_no as "docNo", doc_date as "docDate", taxable_total as taxable, grand_total as total
            """ + SUPPLIES + " order by doc_date desc, id desc")
    Page<Supply> findSupplies(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId,
            @Param("since") LocalDate since, Pageable at);

    /** Their customer claims (returns, WHS-13) from the start date; they are raised and answered there. */
    @Query(nativeQuery = true, value = """
            select id, doc_no as "docNo", doc_date as "docDate", claim_type as type, status, claimed_total as claimed,
                   credit_note_no as "creditNoteNo", credit_amount as credited
              from customer_claim where tenant_id = :tenantId and party_id = :partyId and doc_date >= :since
             order by doc_date desc, id desc limit 500""")
    List<Claim> findClaims(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId, @Param("since") LocalDate since);

    @Query(nativeQuery = true, value = """
            select count(*) filter (where status = 'RESOLVED') as resolved,
                   coalesce(sum(credit_amount) filter (where status = 'RESOLVED'), 0) as credited,
                   count(*) filter (where status = 'OPEN') as open
              from customer_claim where tenant_id = :tenantId and party_id = :partyId and doc_date between :from and :to""")
    ClaimFigures claimFigures(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId,
            @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Party merge: the arrangement follows the customer that stays, unless that one already is a sub-stockist. */
    @Modifying
    @Query(nativeQuery = true, value = """
            update sub_stockist set party_id = :keepId, version = version + 1
             where tenant_id = :tenantId and party_id = :mergedId
               and not exists (select 1 from sub_stockist o where o.tenant_id = :tenantId and o.party_id = :keepId)""")
    int repointParty(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);

    long countByTenantIdAndParty_Id(UUID tenantId, UUID partyId);
}
