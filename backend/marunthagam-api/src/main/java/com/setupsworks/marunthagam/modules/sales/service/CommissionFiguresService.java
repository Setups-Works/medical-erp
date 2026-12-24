package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.CommissionFigures;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CommissionFigures}: plain JDBC under RLS; every statement names the tenant; table names come from the enum. */
@Service
@Transactional(readOnly = true)
class CommissionFiguresService implements CommissionFigures {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final NamedParameterJdbcTemplate jdbc;
    private final boolean taxable;

    CommissionFiguresService(NamedParameterJdbcTemplate jdbc,
            @Value("${meno.reporting.salesmen.commission-on:TAXABLE}") String commissionOn) {
        this.jdbc = jdbc;
        this.taxable = !"TOTAL".equalsIgnoreCase(commissionOn);
    }

    @Override
    public String basis() {
        return taxable ? "TAXABLE" : "TOTAL";
    }

    private record Master(UUID id, String code, String name, boolean active, BigDecimal percent) {
    }

    private record Sold(UUID payeeId, UUID partyId, String name, BigDecimal percent, long bills, BigDecimal sales,
            BigDecimal returned) {
    }

    @Override
    public List<Line> lines(UUID tenantId, Payee payee, UUID payeeId, UUID branchId, LocalDate from, LocalDate to) {
        String table = payee == Payee.AGENT ? "agent" : "salesman";
        String id = payee == Payee.AGENT ? "agent_id" : "salesman_id";
        String own = payee == Payee.AGENT ? "agent_commission_percent" : "salesman_commission_percent";
        String value = taxable ? "taxable_total" : "grand_total";
        var params = new MapSqlParameterSource("t", tenantId).addValue("payeeId", payeeId, Types.OTHER)
                .addValue("branchId", branchId, Types.OTHER).addValue("from", Date.valueOf(from), Types.DATE)
                .addValue("to", Date.valueOf(to), Types.DATE);
        List<Master> masters = jdbc.query("select id, code, name, is_active, commission_percent from " + table
                + " where tenant_id = :t and (cast(:payeeId as uuid) is null or id = :payeeId) order by lower(name), id",
                params, (rs, n) -> new Master(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getBoolean(4), rs.getBigDecimal(5)));
        String sql = """
                with x (party_id, kind, amount) as (
                    select party_id, 'S', %1$s from sales_invoice
                     where tenant_id = :t and status = 'POSTED' and doc_date between :from and :to
                       and (cast(:branchId as uuid) is null or branch_id = :branchId)
                    union all
                    select party_id, 'R', %1$s from sales_return
                     where tenant_id = :t and status = 'POSTED' and return_date between :from and :to
                       and (cast(:branchId as uuid) is null or branch_id = :branchId)
                ), y as (
                    select party_id, count(*) filter (where kind = 'S') as bills,
                           coalesce(sum(amount) filter (where kind = 'S'), 0) as sales,
                           coalesce(sum(amount) filter (where kind = 'R'), 0) as returned
                      from x group by party_id
                )
                select c.%2$s as payee_id, c.party_id, p.name, c.%3$s as percent, coalesce(y.bills, 0) as bills,
                       coalesce(y.sales, 0) as sales, coalesce(y.returned, 0) as returned
                  from customer_sales_setup c
                  join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
                  left join y on y.party_id = c.party_id
                 where c.tenant_id = :t and c.%2$s is not null
                   and (cast(:payeeId as uuid) is null or c.%2$s = :payeeId)
                 order by lower(p.name), c.party_id""".formatted(value, id, own);
        Map<UUID, List<Sold>> byPayee = new LinkedHashMap<>();
        jdbc.query(sql, params, (rs, n) -> new Sold(rs.getObject("payee_id", UUID.class),
                rs.getObject("party_id", UUID.class), rs.getString("name"), rs.getBigDecimal("percent"),
                rs.getLong("bills"), rs.getBigDecimal("sales"), rs.getBigDecimal("returned")))
                .forEach(s -> byPayee.computeIfAbsent(s.payeeId(), k -> new ArrayList<>()).add(s));
        return masters.stream().map(m -> line(m, byPayee.getOrDefault(m.id(), List.of()))).toList();
    }

    private static Line line(Master m, List<Sold> sold) {
        long bills = 0;
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal returned = BigDecimal.ZERO;
        BigDecimal exact = BigDecimal.ZERO;
        List<Customer> customers = new ArrayList<>(sold.size());
        for (Sold s : sold) {
            BigDecimal percent = s.percent() != null ? s.percent() : m.percent();
            BigDecimal net = s.sales().subtract(s.returned());
            // Rounded once per payee, from the exact sum, so splitting sales across customers loses no paisa.
            BigDecimal commission = percent == null ? BigDecimal.ZERO : net.multiply(percent).divide(HUNDRED);
            exact = exact.add(commission);
            bills += s.bills();
            sales = sales.add(s.sales());
            returned = returned.add(s.returned());
            customers.add(new Customer(s.partyId(), s.name(), s.bills(), two(s.sales()), two(s.returned()), two(net),
                    percent, two(commission)));
        }
        return new Line(m.id(), m.code(), m.name(), m.active(), m.percent(), bills, two(sales), two(returned),
                two(sales.subtract(returned)), two(exact), customers);
    }

    private static BigDecimal two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
