package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.service.AlertEvaluationService;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The five alert evaluators (NTF-05) on PostgreSQL 17: real rows are seeded with SQL as each business, the evaluator
 * runs as that business, and the notices land in the right inbox, once, honouring the rule and never crossing a
 * business. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class AlertEvaluationIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AlertEvaluationService evaluator;

    /** Everything one business needs to raise all five alerts, with how it is placed against the default rules. */
    private void seed(SignedUp who) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID item = Uuids.v7();
        UUID lowBatch = Uuids.v7();
        UUID farBatch = Uuids.v7();
        UUID customer = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID t = who.tenantId();
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, t);
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, t, company);
            jdbc.update("""
                    insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                    values (?, ?, 'PCM', 'Paracetamol 500', true, now(), now())""", item, t);
            jdbc.update("""
                    insert into item_branch_setting (id, tenant_id, branch_id, item_id, min_qty, created_at, updated_at)
                    values (?, ?, ?, ?, 10, now(), now())""", Uuids.v7(), t, branch, item);
            // On hand 5 (<= 10): low. Expires in 30 days: inside the default 90, outside a threshold of 10.
            batch(t, branch, item, lowBatch, "LOW-1", TODAY.plusDays(30), "5");
            // 100 more that expire in 200 days: not near expiry, and lifts nothing (it is a second ACTIVE batch).
            batch(t, branch, item, farBatch, "FAR-1", TODAY.plusDays(200), "0.5");
            jdbc.update("""
                    insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                    values (?, ?, 'CUSTOMER', 'Sri Medicals', true, now(), now())""", customer, t);
            // Due 5 days ago: overdue by 5 days (default rule: 1 day).
            jdbc.update("""
                    insert into party_opening_bill (id, tenant_id, party_id, bill_no, bill_date, due_date, amount, side,
                                                    created_at, updated_at)
                    values (?, ?, ?, 'INV-1', ?, ?, 1500, 'DR', now(), now())""", Uuids.v7(), t, customer,
                    TODAY.minusDays(40), TODAY.minusDays(5));
            // A supplier's bill (CR) is not owed to us and never raises this alert.
            jdbc.update("""
                    insert into licence (id, tenant_id, company_id, branch_id, kind, number, valid_to, created_at,
                                         updated_at)
                    values (?, ?, ?, null, 'DRUG_RETAIL', 'TN-RET-001', ?, now(), now())""", Uuids.v7(), t, company,
                    TODAY.plusDays(10));
            jdbc.update("""
                    insert into device (id, tenant_id, branch_id, name, status, last_sync_at, created_at, updated_at)
                    values (?, ?, ?, 'Counter 1', 'ACTIVE', ?, now(), now())""", Uuids.v7(), t, branch,
                    java.sql.Timestamp.from(Instant.now().minus(30, ChronoUnit.HOURS)));
            return null;
        });
    }

    private void batch(UUID tenant, UUID branch, UUID item, UUID id, String no, LocalDate expiry, String qty) {
        jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status, created_at,
                                   updated_at)
                values (?, ?, ?, ?, ?, ?, 20, 'ACTIVE', now(), now())""", id, tenant, branch, item, no, expiry);
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                values (?, ?, ?, ?::numeric, now(), now())""", id, tenant, branch, qty);
    }

    private int run(SignedUp who) {
        return TenantContext.callAs(who.tenantId(), null, () -> evaluator.evaluate(who.tenantId()));
    }

    private Map<String, Long> inbox(SignedUp who) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForList(
                "select kind, count(*) as n from notification where tenant_id = ? and user_id = ? group by kind",
                who.tenantId(), who.userId()).stream()
                .collect(Collectors.toMap(r -> (String) r.get("kind"), r -> (Long) r.get("n"))));
    }

    private void saveRule(SignedUp who, String code, boolean enabled, Integer threshold) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into alert_rule (id, tenant_id, type_code, enabled, threshold, created_at, updated_at, version)
                values (?, ?, ?, ?, ?, now(), now(), 1)""", Uuids.v7(), who.tenantId(), code, enabled, threshold));
    }

    @Test
    void raisesTheFiveAlertsOnceAndNotAgain() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "alertall", "items-terms");
        seed(a);

        // Low stock 1, near expiry 2 (the 30-day batch; the 200-day one is outside 90), overdue 1, licence 1, device 1.
        assertThat(run(a)).isEqualTo(5);
        assertThat(inbox(a)).containsEntry("LOW_STOCK", 1L).containsEntry("NEAR_EXPIRY", 1L)
                .containsEntry("CREDIT_OVERDUE", 1L).containsEntry("LICENCE_EXPIRY", 1L)
                .containsEntry("DEVICE_NOT_SYNCED", 1L);

        // Same day, same data: nothing new.
        assertThat(run(a)).isZero();
        assertThat(inbox(a).values().stream().mapToLong(Long::longValue).sum()).isEqualTo(5);
        long claims = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from alert_delivery where tenant_id = ?", Long.class, a.tenantId()));
        assertThat(claims).isEqualTo(5);

        List<Map<String, Object>> rows = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForList(
                "select kind, title, body, link from notification where tenant_id = ? and kind = 'LOW_STOCK'",
                a.tenantId()));
        assertThat(rows.getFirst().get("body").toString()).contains("Paracetamol 500", "Main shop");
        assertThat(rows.getFirst().get("link")).isEqualTo("/inventory/low-stock");
    }

    @Test
    void aSwitchedOffRuleRaisesNothingAndAThresholdIsRespected() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "alertrules", "items-terms");
        seed(a);
        saveRule(a, "LOW_STOCK", false, null);
        saveRule(a, "NEAR_EXPIRY", true, 10);       // the batch expires in 30 days: outside 10
        saveRule(a, "CREDIT_OVERDUE", true, 30);    // due 5 days ago: not 30 days late
        saveRule(a, "LICENCE_EXPIRY", true, 5);     // ends in 10 days: outside 5
        saveRule(a, "DEVICE_NOT_SYNCED", true, 48); // last synced 30 hours ago: inside 48

        assertThat(run(a)).isZero();
        assertThat(inbox(a)).isEmpty();

        // Widening the rules later raises them; the switched-off one stays quiet.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update alert_rule set threshold = 60 where tenant_id = ? and type_code = 'NEAR_EXPIRY'", a.tenantId()));
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update alert_rule set threshold = 3 where tenant_id = ? and type_code = 'CREDIT_OVERDUE'", a.tenantId()));
        assertThat(run(a)).isEqualTo(2);
        assertThat(inbox(a)).containsOnlyKeys("NEAR_EXPIRY", "CREDIT_OVERDUE");
    }

    @Test
    void anotherBusinessesDataNeverReachesThisOne() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "alertxa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "alertxb", "items-terms");
        seed(b); // only B has anything to be told about

        assertThat(run(a)).isZero();
        assertThat(inbox(a)).isEmpty();
        assertThat(inbox(b)).isEmpty();

        assertThat(run(b)).isEqualTo(5);
        assertThat(inbox(b)).hasSize(5);
        assertThat(inbox(a)).isEmpty();
        long aClaims = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from alert_delivery", Long.class));
        assertThat(aClaims).isZero(); // RLS: A cannot see B's claims either
    }

    @Test
    void aBlockedBatchDoesNotCountAsStockOnHand() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "alertblock", "items-terms");
        seed(a);
        // Raise the on-hand above the level only through a BLOCKED batch: it must not lift the item out of "low".
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            UUID branch = jdbc.queryForObject("select id from branch where tenant_id = ?", UUID.class, a.tenantId());
            UUID item = jdbc.queryForObject("select id from item where tenant_id = ?", UUID.class, a.tenantId());
            UUID blocked = Uuids.v7();
            batch(a.tenantId(), branch, item, blocked, "BLK-1", TODAY.plusDays(300), "500");
            jdbc.update("update batch set status = 'BLOCKED' where id = ?", blocked);
            return null;
        });
        run(a);
        assertThat(inbox(a)).containsEntry("LOW_STOCK", 1L);
    }
}
