package com.setupsworks.marunthagam.modules.reporting.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.common.money.GstSetOff;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The credit set-off order in force on a day (global reference data). */
@Repository
public class GstSetOffRuleStore {

    private final NamedParameterJdbcTemplate jdbc;

    GstSetOffRuleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<GstSetOff.Rule> rulesOn(LocalDate day) {
        return jdbc.query("""
                select step, credit_head, liability_head from gst_credit_utilisation
                 where effective_from = (select max(effective_from) from gst_credit_utilisation where effective_from <= :day)""",
                new MapSqlParameterSource("day", Date.valueOf(day)),
                (rs, i) -> new GstSetOff.Rule(rs.getInt("step"), GstSetOff.Head.valueOf(rs.getString("credit_head")),
                        GstSetOff.Head.valueOf(rs.getString("liability_head"))));
    }
}
