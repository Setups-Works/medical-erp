package com.setupsworks.marunthagam.modules.sales.service;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link FieldSelling}: bound parameters, tenant filter plus RLS. */
@Service
class FieldSellingService implements FieldSelling {

    private final NamedParameterJdbcTemplate jdbc;
    private final SalesOrderService orders;
    private final SalesOrderRepository store;

    FieldSellingService(NamedParameterJdbcTemplate jdbc, SalesOrderService orders, SalesOrderRepository store) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<FieldCustomer> customersOf(UUID tenantId, UUID salesmanId) {
        return jdbc.query("""
                select p.id, p.name, p.phone, r.name as route,
                       array(select d.weekday from route_visit_day d where d.tenant_id = c.tenant_id and d.route_id = r.id order by d.weekday) as days
                  from customer_sales_setup c
                  join party p on p.id = c.party_id and p.tenant_id = c.tenant_id and p.is_active
                  left join sales_route r on r.id = c.route_id and r.tenant_id = c.tenant_id and r.is_active
                 where c.tenant_id = :t and c.salesman_id = :s
                 order by lower(r.name) nulls last, lower(p.name), p.id""",
                new MapSqlParameterSource("t", tenantId).addValue("s", salesmanId),
                (rs, i) -> new FieldCustomer(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("phone"),
                        rs.getString("route"), Arrays.asList((Integer[]) rs.getArray("days").getArray())));
    }

    @Override
    @Transactional(readOnly = true)
    public Credit credit(UUID tenantId, UUID customerId) {
        return orders.credit(tenantId, customerId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> usualItems(UUID tenantId, UUID customerId, int limit) {
        return jdbc.queryForList("""
                select item_id from (
                    select l.item_id, o.doc_date from sales_order_line l
                      join sales_order o on o.id = l.order_id and o.tenant_id = l.tenant_id
                     where o.tenant_id = :t and o.party_id = :c and o.status <> 'CANCELLED'
                    union all
                    select l.item_id, i.doc_date from sales_line l
                      join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where i.tenant_id = :t and i.party_id = :c and i.status = 'POSTED') bought
                 group by item_id order by count(*) desc, max(doc_date) desc, item_id limit :n""",
                new MapSqlParameterSource("t", tenantId).addValue("c", customerId).addValue("n", limit), UUID.class);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, RetailerOrdering.OrderView> orders(UUID tenantId, Collection<UUID> orderIds) {
        return store.findByTenantIdAndIdIn(tenantId, orderIds).stream()
                .collect(Collectors.toMap(SalesOrder::getId, o -> RetailerOrderingService.view(o, List.of())));
    }
}
