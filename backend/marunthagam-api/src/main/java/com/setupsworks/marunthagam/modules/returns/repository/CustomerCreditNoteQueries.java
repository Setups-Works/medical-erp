package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.CustomerCreditNotes.Note;
import com.setupsworks.marunthagam.modules.returns.api.CustomerCreditNotes.NotePage;
import com.setupsworks.marunthagam.modules.returns.api.CustomerCreditNotes.NoteTotals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted credit notes of one customer for the customer history page. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
public class CustomerCreditNoteQueries {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerCreditNoteQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public NoteTotals totals(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        if (branchIds.isEmpty()) {
            return new NoteTotals(0, BigDecimal.ZERO);
        }
        return jdbc.queryForObject("""
                select count(*) as n, coalesce(sum(c.grand_total), 0) as total
                  from sales_credit_note c
                 where c.tenant_id = :tenantId and c.party_id = :customerId and c.status = 'POSTED'
                   and c.branch_id in (:branchIds)""", params(tenantId, customerId, branchIds),
                (rs, n) -> new NoteTotals(rs.getLong("n"), rs.getBigDecimal("total")));
    }

    public NotePage notes(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from, LocalDate to,
            int offset, int limit) {
        if (branchIds.isEmpty()) {
            return new NotePage(List.of(), 0, BigDecimal.ZERO);
        }
        MapSqlParameterSource p = params(tenantId, customerId, branchIds).addValue("from", from).addValue("to", to);
        String where = " where c.tenant_id = :tenantId and c.party_id = :customerId and c.status = 'POSTED'"
                + " and c.branch_id in (:branchIds)"
                + " and (cast(:from as date) is null or c.note_date >= :from)"
                + " and (cast(:to as date) is null or c.note_date <= :to)";
        NotePage sums = jdbc.queryForObject("select count(*) as n, coalesce(sum(c.grand_total), 0) as total "
                + "from sales_credit_note c" + where, p,
                (rs, n) -> new NotePage(List.of(), rs.getLong("n"), rs.getBigDecimal("total")));
        if (offset >= sums.totalItems()) {
            return sums;
        }
        List<Note> items = jdbc.query("""
                select c.id, c.credit_note_no, c.note_date, c.branch_id, b.name as branch_name, c.grand_total,
                       c.settle_mode
                  from sales_credit_note c
                  join branch b on b.id = c.branch_id and b.tenant_id = c.tenant_id""" + where
                + " order by c.note_date desc, c.id desc offset :offset limit :limit",
                p.addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Note(rs.getObject("id", UUID.class), rs.getString("credit_note_no"),
                        rs.getObject("note_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("grand_total"), rs.getString("settle_mode")));
        return new NotePage(items, sums.totalItems(), sums.filteredTotal());
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("customerId", customerId)
                .addValue("branchIds", branchIds);
    }
}
