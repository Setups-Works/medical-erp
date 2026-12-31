package com.setupsworks.marunthagam.modules.imports.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * A job a worker left hanging (the server restarted mid-way) is failed by the sweeper, as its own tenant, with a message
 * that says nothing was imported; a job that is merely in flight is left alone.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ImportSweeperIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ImportSweeper sweeper;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void hangingJobsFailAndRecentOnesStay() throws Exception {
        SignedUp t = CrossTenantSupport.signUp(mvc, "sweep", "items-terms");
        UUID file = UUID.randomUUID();
        TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.update("""
                insert into stored_file (id, tenant_id, purpose, original_name, content_type, size_bytes, sha256,
                                         content, created_at, updated_at)
                values (?, ?, 'IMPORT', 'f.csv', 'text/csv', 3, ?, ?, now(), now())""", file, t.tenantId(),
                "a".repeat(64), "a,b".getBytes(StandardCharsets.UTF_8)));
        UUID stuckCommit = job(t, file, "COMMITTING", Instant.now().minus(2, ChronoUnit.HOURS));
        UUID stuckCheck = job(t, file, "VALIDATING", Instant.now().minus(3, ChronoUnit.HOURS));
        UUID recent = job(t, file, "VALIDATING", Instant.now().minus(1, ChronoUnit.MINUTES));
        UUID validated = job(t, file, "VALIDATED", Instant.now().minus(5, ChronoUnit.DAYS));

        sweeper.sweep();

        assertThat(status(t, stuckCommit)).isEqualTo("FAILED");
        assertThat(status(t, stuckCheck)).isEqualTo("FAILED");
        assertThat(status(t, recent)).isEqualTo("VALIDATING");
        assertThat(status(t, validated)).isEqualTo("VALIDATED"); // waiting for a person is not hanging
        String message = TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.queryForObject(
                "select message from import_job where id = ?", String.class, stuckCommit));
        assertThat(message).contains("Nothing from this attempt was imported");
        Long audited = TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'IMPORT_JOB' and summary = 'Import failed'",
                Long.class));
        assertThat(audited).isEqualTo(2);
    }

    private UUID job(SignedUp t, UUID file, String status, Instant updatedAt) {
        UUID id = UUID.randomUUID();
        TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.update("""
                insert into import_job (id, tenant_id, type, status, file_id, original_name, created_at, updated_at)
                values (?, ?, 'items', ?, ?, 'f.csv', ?, ?)""", id, t.tenantId(), status, file,
                Timestamp.from(updatedAt), Timestamp.from(updatedAt)));
        return id;
    }

    private String status(SignedUp t, UUID id) {
        return TenantContext.callAs(t.tenantId(), t.userId(), () -> jdbc.queryForObject(
                "select status from import_job where id = ?", String.class, id));
    }
}
