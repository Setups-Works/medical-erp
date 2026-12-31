package com.setupsworks.marunthagam.modules.tenancy.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The branch's own number series (not the ones tied to a computer) are copied to the new branch with the counter back at 1 (PLT-31). Two series never print the same number text in a financial year (GST invoice rule 46), so
 * the prefix is made new for the target: the source branch's code in it is swapped for the target's, else the target's code is added; a prefix that still clashes, or doesn't fit the length limit, is left out and named. The
 * financial year is the same when both branches are in one company, else the target company's year that starts on the same date.
 */
@Component
class SeriesBranchCloner implements BranchCloner {

    private final NamedParameterJdbcTemplate jdbc;

    SeriesBranchCloner(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "SERIES";
    }

    @Override
    public String label() {
        return "Number series";
    }

    @Override
    public String description() {
        return "The branch's own series with new prefixes for the new branch, counting from 1. Series tied to a computer are not copied.";
    }

    @Override
    public boolean mergeable() {
        return true;
    }

    @Override
    public long count(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("select count(*) from number_series where tenant_id = :t and branch_id = :b and device_id is null", new MapSqlParameterSource("t", tenantId).addValue("b", branchId), Long.class);
    }

    private record Row(UUID id, String docType, UUID fyId, String prefix, int padding, boolean active) {
    }

    @Override
    public Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now) {
        MapSqlParameterSource sp = new MapSqlParameterSource("t", tenantId).addValue("b", source);
        String sourceCode = jdbc.queryForObject("select code from branch where tenant_id = :t and id = :b", sp, String.class);
        String targetCode = jdbc.queryForObject("select code from branch where tenant_id = :t and id = :b", new MapSqlParameterSource("t", tenantId).addValue("b", target), String.class);
        UUID sourceCompany = jdbc.queryForObject("select company_id from branch where tenant_id = :t and id = :b", sp, UUID.class);
        UUID targetCompany = jdbc.queryForObject("select company_id from branch where tenant_id = :t and id = :b", new MapSqlParameterSource("t", tenantId).addValue("b", target), UUID.class);
        List<Row> rows = jdbc.query("select id, doc_type, fy_id, prefix, padding, is_active from number_series where tenant_id = :t and branch_id = :b and device_id is null order by doc_type, fy_id", sp,
                (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getInt(5), rs.getBoolean(6)));
        long copied = 0;
        long noYear = 0;
        long clash = 0;
        for (Row r : rows) {
            UUID fy = r.fyId();
            if (!sourceCompany.equals(targetCompany)) {
                fy = jdbc.queryForList("select t.id from financial_year t join financial_year s on s.start_date = t.start_date where s.tenant_id = :t and s.id = :fy and t.tenant_id = :t and t.company_id = :c", new MapSqlParameterSource("t", tenantId).addValue("fy", r.fyId()).addValue("c", targetCompany), UUID.class).stream().findFirst().orElse(null);
            }
            if (fy == null) {
                noYear++;
                continue;
            }
            String prefix = newPrefix(r.prefix(), sourceCode, targetCode, r.padding());
            if (prefix == null) {
                clash++;
                continue;
            }
            int n = jdbc.update("insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, device_id, prefix, padding, next_value, is_active, issued_count, last_issued_at, created_at, created_by, updated_at, updated_by) "
                    + "values (:id, :t, :to, :dt, :fy, null, :p, :pad, 1, :a, 0, null, :now, :by, :now, :by) on conflict do nothing",
                    new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("to", target).addValue("dt", r.docType()).addValue("fy", fy).addValue("p", prefix).addValue("pad", r.padding()).addValue("a", r.active()).addValue("now", Timestamp.from(now)).addValue("by", by));
            if (n == 1) {
                copied++;
            } else {
                clash++;
            }
        }
        StringBuilder note = new StringBuilder();
        if (noYear > 0) {
            note.append(noYear).append(" left out: the new branch's company has no matching financial year. ");
        }
        if (clash > 0) {
            note.append(clash).append(" left out: the new prefix is already used or too long; add them on the Number series page.");
        }
        return new Outcome(copied, noYear + clash, note.isEmpty() ? null : note.toString().trim());
    }

    /** The target's prefix, or null when it can't fit the length limit. */
    static String newPrefix(String prefix, String sourceCode, String targetCode, int padding) {
        String base = prefix.toUpperCase(Locale.ROOT);
        String next = base.contains(sourceCode.toUpperCase(Locale.ROOT)) ? base.replace(sourceCode.toUpperCase(Locale.ROOT), targetCode.toUpperCase(Locale.ROOT)) : base + targetCode.toUpperCase(Locale.ROOT);
        return next.length() + NumberSeriesService.FIXED_LENGTH + padding > NumberSeriesService.MAX_LENGTH || next.length() > 10 ? null : next;
    }
}
