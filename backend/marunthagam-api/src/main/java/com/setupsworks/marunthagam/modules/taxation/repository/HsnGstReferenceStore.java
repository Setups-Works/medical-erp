package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** GST rates of pharmacy HSN codes (hsn_gst_reference), the same for every tenant. */
@Repository
public class HsnGstReferenceStore {

    public record Row(String hsn, String appliesTo, BigDecimal rate, LocalDate effectiveFrom) {
    }

    private final JdbcTemplate jdbc;

    HsnGstReferenceStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Rows of the longest listed heading that {@code hsn} starts with, latest rate in force on {@code on}. */
    public List<Row> closest(String hsn, LocalDate on) {
        return jdbc.query("""
                with hit as (
                    select r.* from hsn_gst_reference r
                    where ? like r.hsn || '%' and r.effective_from <= ?
                )
                select hsn, applies_to, rate, effective_from from hit h
                where length(hsn) = (select max(length(hsn)) from hit)
                  and effective_from = (select max(effective_from) from hit x where x.hsn = h.hsn)
                order by sort_order
                """, (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getBigDecimal(3),
                rs.getObject(4, LocalDate.class)), hsn, on);
    }
}
