package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesTarget;
import com.setupsworks.marunthagam.modules.sales.domain.TargetScope;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesTargetRepository extends JpaRepository<SalesTarget, UUID> {

    /** What a target has sold so far, net of returns. */
    interface Achieved {

        UUID getId();

        BigDecimal getValue();

        BigDecimal getQty();
    }

    UUID ANYONE = new UUID(0, 0);

    /** The targets whose period touches the dates. {@code pattern}: "%" finds all. */
    String FILTER = "\n" + """
             where t.tenantId = :tenantId and t.from <= :to and t.to >= :from and t.scope in :scopes
               and (:anySalesman = true or t.salesman.id = :salesmanId)
               and (lower(s.name) like :pattern escape '!' or lower(t.area) like :pattern escape '!'
                    or lower(m.name) like :pattern escape '!' or lower(i.name) like :pattern escape '!')""";

    /** The first recorded address decides the area, as in party's PartyAreas (UUIDv7 ids are time-ordered). */
    String IN_AREA = " lower(t.area) = (select lower(btrim(a.city)) from party_address a where a.tenant_id = t.tenant_id "
            + "and a.party_id = d.party_id order by a.id limit 1) ";

    String FOR_SALESMAN = "(t.salesman_id is null or exists (select 1 from customer_sales_setup c where c.tenant_id = t.tenant_id "
            + "and c.party_id = d.party_id and c.salesman_id = t.salesman_id))";

    String SOLD = " d.tenant_id = t.tenant_id and d.status = 'POSTED' and d.sale_type = 'WHOLESALE' "
            + "and d.doc_date between t.period_from and t.period_to and (t.branch_id is null or d.branch_id = t.branch_id) and " + FOR_SALESMAN + " ";

    /** A return follows the type of the invoice it returns; one without an invoice counts when the customer is a wholesale retailer. */
    String RETURNED = " d.tenant_id = t.tenant_id and d.status = 'POSTED' and d.return_date between t.period_from and t.period_to "
            + "and (t.branch_id is null or d.branch_id = t.branch_id) and coalesce((select o.sale_type from sales_invoice o where o.id = d.sales_invoice_id "
            + "and o.tenant_id = d.tenant_id), (select case when p.party_type = 'RETAILER' then 'WHOLESALE' end from party p where p.id = d.party_id "
            + "and p.tenant_id = d.tenant_id)) = 'WHOLESALE' and " + FOR_SALESMAN + " ";

    /** A medicine merged into the target's one keeps its old lines, so both count. */
    String OF_ITEM = " exists (select 1 from item x where x.id = l.item_id and x.tenant_id = l.tenant_id and "
            + "((t.scope = 'COMPANY' and x.manufacturer_id = t.manufacturer_id) or (t.scope = 'PRODUCT' and (x.id = t.item_id or x.merged_into_id = t.item_id)))) ";

    /** Latest period first, then by name. */
    @Query(value = """
            select t from SalesTarget t left join fetch t.salesman s left join fetch t.manufacturer m left join fetch t.item i
              left join fetch t.branch""" + FILTER + """

             order by t.to desc, t.from desc, lower(case t.scope when TargetScope.SALESMAN then s.name when TargetScope.AREA then t.area
                      when TargetScope.COMPANY then m.name else i.name end), t.id""",
            countQuery = """
            select count(t) from SalesTarget t left join t.salesman s left join t.manufacturer m left join t.item i""" + FILTER)
    Page<SalesTarget> search(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("scopes") Collection<TargetScope> scopes, @Param("anySalesman") boolean anySalesman,
            @Param("salesmanId") UUID salesmanId, @Param("pattern") String pattern, Pageable at);

    /** Every target that has a salesman, for the leaderboard. */
    @Query("""
            select t from SalesTarget t join fetch t.salesman s left join fetch t.manufacturer left join fetch t.item left join fetch t.branch
             where t.tenantId = :tenantId and t.from <= :to and t.to >= :from order by lower(s.name), s.id, t.id""")
    List<SalesTarget> findWithSalesman(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    Optional<SalesTarget> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from SalesTarget t where t.tenantId = :tenantId and t.id = :id")
    Optional<SalesTarget> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Posted wholesale invoices less posted returns in each target's period. A salesman's or an area's sales are the
     * documents' totals before GST (as in the Salesman report); a company's or a medicine's are its lines. Replacements
     * given free are left out of the packs.
     */
    @Query(nativeQuery = true, value = """
            select t.id, coalesce(sum(x.value), 0) as value, coalesce(sum(x.qty), 0) as qty
              from sales_target t
              left join lateral (
                select d.taxable_total as value, 0 as qty from sales_invoice d
                 where t.scope in ('SALESMAN', 'AREA') and """ + SOLD + """
             and (t.scope = 'SALESMAN' or """ + IN_AREA + """
             )
                union all
                select -d.taxable_total, 0 from sales_return d
                 where t.scope in ('SALESMAN', 'AREA') and """ + RETURNED + """
             and (t.scope = 'SALESMAN' or """ + IN_AREA + """
             )
                union all
                select l.taxable, case when l.replacement then 0 else l.qty end from sales_invoice d
                  join sales_line l on l.invoice_id = d.id and l.tenant_id = d.tenant_id
                 where t.scope in ('COMPANY', 'PRODUCT') and """ + SOLD + """
             and """ + OF_ITEM + """

                union all
                select -l.taxable, -l.qty from sales_return d
                  join sales_return_line l on l.return_id = d.id and l.tenant_id = d.tenant_id
                 where t.scope in ('COMPANY', 'PRODUCT') and """ + RETURNED + """
             and """ + OF_ITEM + """

              ) x on true
             where t.tenant_id = :tenantId and t.id in (:ids) group by t.id""")
    List<Achieved> findAchieved(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** The areas customers are in, spelt as first recorded. */
    @Query(nativeQuery = true, value = """
            select (array_agg(x.city order by x.id))[1] from (
                select distinct on (a.party_id) a.party_id, a.id, btrim(a.city) as city from party_address a
                  join party p on p.id = a.party_id and p.tenant_id = a.tenant_id
                 where a.tenant_id = :tenantId and p.party_type in ('CUSTOMER', 'RETAILER') order by a.party_id, a.id) x
             group by lower(x.city) order by lower(x.city)""")
    List<String> findAreas(@Param("tenantId") UUID tenantId);

    /** Medicine merge: targets follow the medicine that stays, unless it already has the same target. */
    @Modifying
    @Query(nativeQuery = true, value = """
            update sales_target t set item_id = :keepId, version = t.version + 1
             where t.tenant_id = :tenantId and t.item_id = :mergedId and not exists (select 1 from sales_target o
                   where o.tenant_id = t.tenant_id and o.item_id = :keepId and o.salesman_id is not distinct from t.salesman_id
                     and o.branch_id is not distinct from t.branch_id and o.measure = t.measure
                     and o.period_from = t.period_from and o.period_to = t.period_to)""")
    void repointItem(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);
}
