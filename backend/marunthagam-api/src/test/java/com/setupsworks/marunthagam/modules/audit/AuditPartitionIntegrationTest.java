package com.setupsworks.marunthagam.modules.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditLogStore.MonthPartition;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Monthly {@code audit_log} partitions are kept ahead by the app, which connects as {@code meno_app} (no DDL rights)
 * and goes through the owner-run {@code audit_log_ensure_months}: missing months are created back to back with the
 * existing ones, a second run changes nothing, a month whose rows already sit in the default partition is reported
 * instead of failing, and the app role still can't create tables itself. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=partition-terms"
})
@AutoConfigureMockMvc
class AuditPartitionIntegrationTest {

    /** Past the 2027-12 partitions the first audit migration creates, whatever "now" is while the suite runs. */
    private static final int AHEAD = 16;

    @Autowired
    private AuditLogStore store;

    @Autowired
    private JdbcTemplate appJdbc;

    @Autowired
    private AdminSql admin;

    @Autowired
    private MockMvc mvc;

    @Test
    void createsMissingMonthsBackToBackAndIsIdempotent() {
        LocalDate first = currentMonth();
        store.ensureMonths(AHEAD);

        for (int i = 0; i <= AHEAD; i++) {
            assertThat(partitionExists(first.plusMonths(i))).as("partition for %s", first.plusMonths(i)).isTrue();
        }
        assertContiguous();
        assertThat(store.ensureMonths(AHEAD)).as("second run").isEmpty();
    }

    @Test
    void reportsAMonthWhoseRowsAreAlreadyInTheDefaultPartition() throws Exception {
        UUID tenantId = CrossTenantSupport.signUp(mvc, "partition", "partition-terms").tenantId();
        // Far enough ahead that no run has created it; rolled back so other tests never see the row.
        LocalDate blockedMonth = currentMonth().plusMonths(30);

        try (Connection c = admin.jdbc().getDataSource().getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement insert = c.prepareStatement("""
                    insert into audit_log (id, tenant_id, action, entity_type, summary, at)
                    values (?, ?, 'UPDATE', 'TENANT', 'Synthetic row', (?::date + interval '3 days') at time zone 'UTC')""")) {
                insert.setObject(1, UUID.randomUUID());
                insert.setObject(2, tenantId);
                insert.setObject(3, blockedMonth);
                insert.executeUpdate();
            }
            List<MonthPartition> result = new ArrayList<>();
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("select month, created, blocked from audit_log_ensure_months(32)")) {
                while (rs.next()) {
                    result.add(new MonthPartition(rs.getObject(1, LocalDate.class), rs.getBoolean(2),
                            rs.getBoolean(3)));
                }
            }
            assertThat(result).contains(new MonthPartition(blockedMonth, false, true));
            assertThat(result).filteredOn(MonthPartition::blocked).hasSize(1);
            c.rollback();
        }
    }

    @Test
    void refusesAnOutOfRangeHorizon() {
        assertThatThrownBy(() -> store.ensureMonths(37)).hasMessageContaining("between 0 and 36");
        assertThatThrownBy(() -> store.ensureMonths(-1)).hasMessageContaining("between 0 and 36");
    }

    @Test
    void theAppRoleCannotCreateTablesItself() {
        assertThatThrownBy(() -> appJdbc.execute(
                "create table audit_log_2099_01 partition of audit_log for values from ('2099-01-01') to ('2099-02-01')"))
                .hasStackTraceContaining("permission denied");
    }

    private LocalDate currentMonth() {
        return admin.jdbc().queryForObject("select date_trunc('month', now() at time zone 'UTC')::date",
                LocalDate.class);
    }

    private boolean partitionExists(LocalDate month) {
        return Boolean.TRUE.equals(admin.jdbc().queryForObject("select to_regclass(?) is not null", Boolean.class,
                "audit_log_" + month.getYear() + "_" + String.format("%02d", month.getMonthValue())));
    }

    /** Each monthly partition starts exactly where the previous one ends: no gaps, no overlaps. */
    private void assertContiguous() {
        List<String> gaps = admin.jdbc().queryForList("""
                with b as (
                    select c.relname,
                           substring(pg_get_expr(c.relpartbound, c.oid) from 'FROM \\(''([^'']+)''\\)')::timestamptz lo,
                           substring(pg_get_expr(c.relpartbound, c.oid) from 'TO \\(''([^'']+)''\\)')::timestamptz hi
                      from pg_inherits i join pg_class c on c.oid = i.inhrelid
                     where i.inhparent = 'audit_log'::regclass and c.relname <> 'audit_log_default')
                select relname from (select relname, lo, lag(hi) over (order by lo) prev_hi from b) x
                 where prev_hi is not null and prev_hi <> lo""", String.class);
        assertThat(gaps).isEmpty();
    }
}
