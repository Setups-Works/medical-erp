package com.setupsworks.marunthagam.modules.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.audit.service.AuditAnchorJob;
import com.setupsworks.marunthagam.modules.audit.service.AuditKeys;
import com.setupsworks.marunthagam.modules.audit.service.AuditStreamDelivery;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Tamper-evident audit log (SEC-01), export (ADM-18) and streaming (ADM-18) on PostgreSQL 17: entries are chained
 * with no gaps; a change made behind the application's back (as the database owner) is found and named; a signed
 * anchor catches a removed tail; the CSV / JSON download is complete, audited and safe in a spreadsheet; the stream
 * posts signed batches in order and other businesses see none of it. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=chain-terms",
        "meno.audit.keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "meno.audit.key-id=k1",
        "meno.audit.stream.allow-insecure=true",
        "meno.audit.stream.poll-ms=3600000",
        "meno.audit.chain.enabled=false"
})
@AutoConfigureMockMvc
class AuditChainExportStreamIntegrationTest {

    private static final String URL = "/api/v1/audit-events";
    private static final String STREAMS = "/api/v1/audit-stream-endpoints";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminSql admin;

    @Autowired
    AuditAnchorJob anchors;

    @Autowired
    AuditStreamDelivery delivery;

    @Test
    void entriesAreChainedAndAChangeBehindTheApplicationsBackIsFound() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chain", "chain-terms");
        makeEntries(owner, 3);

        long chained = count("select count(*) from audit_log where tenant_id = ? and seq is not null", owner.tenantId());
        long last = admin.jdbc().queryForObject("select max(seq) from audit_log where tenant_id = ?", Long.class,
                owner.tenantId());
        assertThat(chained).isEqualTo(last).isGreaterThanOrEqualTo(3);

        call(post(URL + "/integrity/verify"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true)).andExpect(jsonPath("$.rowsChecked").value((int) chained));

        // Someone with the database owner's rights edits one entry's text.
        tamper("update audit_log set summary = 'Nothing happened here' where tenant_id = '" + owner.tenantId()
                + "' and seq = 2");
        call(post(URL + "/integrity/verify"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false)).andExpect(jsonPath("$.brokenSeq").value(2))
                .andExpect(jsonPath("$.reason").value(org.hamcrest.Matchers.containsString("was changed")));
    }

    @Test
    void aRemovedTailAndASignedAnchorAreCaught() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "anchor", "chain-terms");
        makeEntries(owner, 4);
        anchors.run();
        call(get(URL + "/integrity"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.anchors").value(1)).andExpect(jsonPath("$.signingConfigured").value(true))
                .andExpect(jsonPath("$.lastCheck.ok").value(true));

        long head = admin.jdbc().queryForObject("select max(seq) from audit_log where tenant_id = ?", Long.class,
                owner.tenantId());
        // The newest two entries are removed and the head table is rewritten to match: only the anchor still knows.
        tamper("delete from audit_log where tenant_id = '" + owner.tenantId() + "' and seq > " + (head - 2),
                "update audit_chain_head set last_seq = " + (head - 2) + ", last_hash = (select hash from audit_log "
                        + "where tenant_id = '" + owner.tenantId() + "' and seq = " + (head - 2) + ") where tenant_id = '"
                        + owner.tenantId() + "'");
        call(post(URL + "/integrity/verify"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.reason").value(org.hamcrest.Matchers.containsString("signed anchor")));
        assertThat(anchors.run()).isGreaterThanOrEqualTo(1);   // other tests' tampered businesses count too
        call(get(URL + "/integrity"), owner.bearer(), null).andExpect(jsonPath("$.lastCheck.ok").value(false));
    }

    @Test
    void exportHoldsEveryEntryIsAuditedAndKeepsFormulasFromRunning() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "export", "chain-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "export-other", "chain-terms");
        makeEntries(owner, 2);
        String json = call(get(URL + "/export?format=JSON"), owner.bearer(), null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(json, "$.total")).isEqualTo(2);
        assertThat((List<?>) JsonPath.read(json, "$.entries")).hasSize(JsonPath.<Integer>read(json, "$.total"));
        assertThat((String) JsonPath.read(json, "$.entries[0].hash")).hasSize(64);
        assertThat(json).doesNotContain(other.tenantId().toString()).doesNotContain(other.email());

        String csv = call(get(URL + "/export?format=CSV"), owner.bearer(), null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).startsWith("﻿Number,When (UTC),Person,Action");
        assertThat(csv).doesNotContain(other.email());

        // The download itself was written to the trail.
        call(get(URL + "?action=EXPORT&entityType=AUDIT_LOG"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2));

        call(get(URL + "/export?from=2030-01-02T00:00:00Z&to=2030-01-01T00:00:00Z"), owner.bearer(), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUDIT_RANGE_INVALID"));
    }

    @Test
    void csvCellsThatLookLikeFormulasAreDefused() {
        assertThat(com.setupsworks.marunthagam.modules.audit.service.AuditExportService.csv("=HYPERLINK(\"x\")"))
                .isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(com.setupsworks.marunthagam.modules.audit.service.AuditExportService.csv("a,b")).isEqualTo("\"a,b\"");
        assertThat(com.setupsworks.marunthagam.modules.audit.service.AuditExportService.csv("plain")).isEqualTo("plain");
    }

    @Test
    void streamPostsSignedBatchesInOrderAndRetriesAfterAFailure() throws Exception {
        List<String> bodies = new CopyOnWriteArrayList<>();
        List<String> signatures = new CopyOnWriteArrayList<>();
        AtomicInteger answer = new AtomicInteger(500);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", ex -> {
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            signatures.add(ex.getRequestHeaders().getFirst("X-Meno-Signature"));
            ex.sendResponseHeaders(answer.get(), -1);
            ex.close();
        });
        server.start();
        try {
            SignedUp owner = CrossTenantSupport.signUp(mvc, "stream", "chain-terms");
            SignedUp other = CrossTenantSupport.signUp(mvc, "stream-other", "chain-terms");
            String created = call(post(STREAMS), owner.bearer(), """
                    {"label":"SIEM","url":"http://127.0.0.1:%d/hook"}""".formatted(server.getAddress().getPort()))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.secret").value(
                            org.hamcrest.Matchers.startsWith("whsec_"))).andReturn().getResponse().getContentAsString();
            String id = JsonPath.read(created, "$.endpoint.id");
            String secret = JsonPath.read(created, "$.secret");

            makeEntries(owner, 2);
            makeEntries(other, 1);
            assertThat(delivery.deliverDue()).isZero();          // the receiver answers 500
            assertThat(bodies).hasSize(1);
            call(get(STREAMS), owner.bearer(), null).andExpect(jsonPath("$[0].failures").value(1))
                    .andExpect(jsonPath("$[0].deliveredUpTo").value(0));

            // Backed off: the next pass leaves it alone until it is due again.
            assertThat(delivery.deliverDue()).isZero();
            assertThat(bodies).hasSize(1);
            admin.jdbc().update("update audit_stream_endpoint set next_attempt_at = now() where id = ?::uuid", id);

            answer.set(200);
            int delivered = delivery.deliverDue();
            assertThat(delivered).isGreaterThanOrEqualTo(2);
            String body = bodies.get(bodies.size() - 1);
            assertThat((List<?>) JsonPath.read(body, "$.events")).hasSize(delivered);
            assertThat(body).doesNotContain(other.tenantId().toString()).doesNotContain(other.email());
            long first = ((Number) JsonPath.read(body, "$.events[0].number")).longValue();
            List<Integer> numbers = JsonPath.read(body, "$.events[*].number");
            long lastNumber = numbers.get(numbers.size() - 1);
            assertThat(lastNumber - first).isEqualTo(delivered - 1L);   // in order, no gap

            String header = signatures.get(signatures.size() - 1);
            String stamp = header.substring(2, header.indexOf(','));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(java.util.HexFormat.of().parseHex(secret.substring("whsec_".length())),
                    "HmacSHA256"));
            assertThat(header).endsWith("v1=" + AuditKeys.hex(mac.doFinal((stamp + "." + body)
                    .getBytes(StandardCharsets.UTF_8))));

            call(get(STREAMS), owner.bearer(), null).andExpect(jsonPath("$[0].failures").value(0))
                    .andExpect(jsonPath("$[0].deliveredUpTo").value(lastNumber));
            call(get(STREAMS), other.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            call(delete(STREAMS + "/" + id), other.bearer(), null).andExpect(status().isNotFound());
            call(put(STREAMS + "/" + id), other.bearer(), """
                    {"label":"x","url":"https://example.com/h"}""").andExpect(status().isNotFound());
            call(post(STREAMS + "/" + id + "/rotate-secret"), other.bearer(), null).andExpect(status().isNotFound());

            String rotated = call(post(STREAMS + "/" + id + "/rotate-secret"), owner.bearer(), null)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat((String) JsonPath.read(rotated, "$.secret")).isNotEqualTo(secret);
            call(delete(STREAMS + "/" + id), owner.bearer(), null).andExpect(status().isNoContent());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void streamAddressesAreCheckedAndOnlyThePermittedManageThem() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "guard", "chain-terms");
        call(post(STREAMS), owner.bearer(), """
                {"label":"","url":"https://example.com/h"}""").andExpect(status().isBadRequest());
        call(post(STREAMS), owner.bearer(), """
                {"label":"Bad","url":"ftp://example.com/h"}""").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUDIT_STREAM_URL_INVALID"));
        call(post(STREAMS), owner.bearer(), """
                {"label":"Dup","url":"https://user:pw@example.com/h"}""").andExpect(status().isBadRequest());
        call(get(STREAMS), "Bearer not-a-token", null).andExpect(status().isUnauthorized());
        assertThat(com.setupsworks.marunthagam.common.web.PublicUrlGuard.problem("https://127.0.0.1/h", false))
                .contains("private network");
        assertThat(com.setupsworks.marunthagam.common.web.PublicUrlGuard.problem("http://example.com/h", false))
                .contains("https://");
    }

    // ---------- helpers ----------

    /** Writes {@code n} more entries through the real API (role changes), on top of the sign-up ones. */
    private void makeEntries(SignedUp owner, int n) throws Exception {
        for (int i = 0; i < n; i++) {
            call(post("/api/v1/admin/roles"), owner.bearer(), """
                    {"label":"Role %s","copyFrom":"PHARMACIST"}""".formatted(UUID.randomUUID().toString().substring(0, 8)))
                    .andExpect(status().isCreated());
        }
    }

    private long count(String sql, Object... args) {
        Long n = admin.jdbc().queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    /** Runs statements as the database owner with triggers off, as an insider or a restored backup could. */
    private void tamper(String... statements) {
        admin.jdbc().execute((java.sql.Connection c) -> {
            try (java.sql.Statement s = c.createStatement()) {
                s.execute("set session_replication_role = replica");
                for (String sql : statements) {
                    s.execute(sql);
                }
            }
            return null;
        });
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String bearer, String body) throws Exception {
        request.header("Authorization", bearer);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }
}
