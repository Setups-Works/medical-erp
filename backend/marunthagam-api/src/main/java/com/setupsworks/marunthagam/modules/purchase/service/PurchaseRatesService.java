package com.setupsworks.marunthagam.modules.purchase.service;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseRates;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseRates} over posted purchase lines, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class PurchaseRatesService implements PurchaseRates {

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseRatesService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, Bought> bought(UUID tenantId, UUID branchId, LocalDate from, LocalDate to,
            Collection<UUID> itemIds) {
        Map<UUID, Bought> result = new LinkedHashMap<>();
        if (itemIds.isEmpty()) {
            return result;
        }
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", branchId, Types.OTHER)
                .addValue("from", from == null ? null : Date.valueOf(from), Types.DATE)
                .addValue("to", to == null ? null : Date.valueOf(to), Types.DATE)
                .addValue("items", itemIds);
        jdbc.query("""
                select l.item_id, sum(l.qty) as qty, sum(l.taxable) as taxable,
                       (array_agg(l.rate order by h.doc_date, h.created_at, l.line_no))[1] as first_rate,
                       (array_agg(l.rate order by h.doc_date desc, h.created_at desc, l.line_no desc))[1] as last_rate
                  from purchase_line l
                  join purchase_invoice h on h.id = l.invoice_id and h.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and h.status = 'POSTED' and l.item_id in (:items)
                   and (cast(:branchId as uuid) is null or h.branch_id = :branchId)
                   and (cast(:from as date) is null or h.doc_date >= :from)
                   and (cast(:to as date) is null or h.doc_date <= :to)
                 group by l.item_id
                """, p, rs -> {
                    result.put(rs.getObject("item_id", UUID.class), new Bought(rs.getBigDecimal("qty"),
                            rs.getBigDecimal("taxable"), rs.getBigDecimal("first_rate"),
                            rs.getBigDecimal("last_rate")));
                });
        return result;
    }
}
