package com.setupsworks.marunthagam.performance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.json.JsonMapper;

/**
 * Performance budgets in CI (PLT-43): item search p95 and the POS bill save p95 are measured on a real PostgreSQL against the numbers in {@code contracts/performance/budgets.json}; a broken budget fails this test and so
 * the build (Backend verify). The keystroke and page-load budgets are measured in the browser by the Playwright spec {@code perf-budgets.spec.ts} against the same file. The data is synthetic: a shop with a few thousand
 * medicines so the search is not trivially empty. The numbers also go to {@code target/perf-results.json} for the Reliability page and for trend checks.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=perf-terms",
        "meno.rate-limit.enabled=false",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class PerformanceBudgetIntegrationTest {

    private static final String ITEMS = "/api/v1/pos/items";
    private static final String BILLS = "/api/v1/pos/bills";
    private static final int EXTRA_ITEMS = 3000;
    private static final int SEARCHES = 120;
    private static final int BILLS_SAVED = 60;
    private static final int WARM_UP = 10;

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    EmailSender emailSender;

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    private static double p95(List<Double> ms) {
        List<Double> s = new ArrayList<>(ms);
        Collections.sort(s);
        return s.get((int) Math.ceil(s.size() * 0.95) - 1);
    }

    private static long budget(String code) throws Exception {
        for (var b : JsonMapper.builder().build().readTree(Files.readString(Path.of("../../contracts/performance/budgets.json"))).get("budgets")) {
            if (code.equals(b.get("code").asText())) {
                return b.get("thresholdMs").asLong();
            }
        }
        throw new IllegalStateException("No budget " + code);
    }

    @Test
    void itemSearchAndBillSaveStayInsideTheirBudgets() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "perfowner", "perf-terms");
        Shop shop = shop(owner);
        // A realistic catalogue: thousands of medicines, so the search has something to rank.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, composition, hsn_code, pack_type, pack_quantity, pack_label, is_active, created_at, updated_at)
                select gen_random_uuid(), ?, 'Medicine ' || g || ' ' || (array['Tablet','Syrup','Capsule','Gel'])[1 + g % 4], 'Salt ' || (g % 400), '30049099', 'STRIP', 10, 'Strip of 10', true, now(), now()
                from generate_series(1, ?) g""", owner.tenantId(), EXTRA_ITEMS));
        String[] queries = { "feverfix", "paracet", "medicine 12", "salt 7", "8901234567890", "tablet" };

        List<Double> search = new ArrayList<>();
        for (int i = 0; i < SEARCHES + WARM_UP; i++) {
            long t0 = System.nanoTime();
            get(owner.bearer(), ITEMS + "?q=" + queries[i % queries.length].replace(" ", "%20")).andExpect(status().isOk());
            double ms = (System.nanoTime() - t0) / 1_000_000.0;
            if (i >= WARM_UP) {
                search.add(ms);
            }
        }
        List<Double> save = new ArrayList<>();
        String line = line(shop.early(), shop, "\"qty\":\"1\"");
        for (int i = 0; i < BILLS_SAVED + WARM_UP; i++) {
            String body = "{\"customerName\":\"Walk in\",\"lines\":[" + line + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}";
            long t0 = System.nanoTime();
            send(owner.bearer(), BILLS, body, UUID.randomUUID()).andExpect(status().isCreated());
            double ms = (System.nanoTime() - t0) / 1_000_000.0;
            if (i >= WARM_UP) {
                save.add(ms);
            }
        }
        double searchP95 = p95(search);
        double saveP95 = p95(save);
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/perf-results.json"), "{\"measuredAt\":\"" + java.time.Instant.now() + "\",\"results\":[{\"code\":\"ITEM_SEARCH\",\"valueMs\":" + Math.round(searchP95 * 100) / 100.0
                + ",\"samples\":" + search.size() + "},{\"code\":\"BILL_SAVE\",\"valueMs\":" + Math.round(saveP95 * 100) / 100.0 + ",\"samples\":" + save.size() + "}]}");
        assertThat(searchP95).as("item search p95 in ms (budget in contracts/performance/budgets.json)").isLessThanOrEqualTo((double) budget("ITEM_SEARCH"));
        assertThat(saveP95).as("POS bill save p95 in ms (budget in contracts/performance/budgets.json)").isLessThanOrEqualTo((double) budget("BILL_SAVE"));
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                .header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String line(UUID batch, Shop shop, String rest) {
        return "{\"itemId\":\"" + shop.item() + "\",\"batchId\":\"" + batch + "\"," + rest + "}";
    }

    /** A shop with a number series, a medicine with a rate, and two batches of 100,000 strips at MRP 112. */
    private Shop shop(SignedUp who) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate start = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        UUID company = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", shop.fy(), who.tenantId(), company, start,
                    start.plusYears(1).minusDays(1), start);
            UUID maker = Uuids.v7();
            jdbc.update("""
                    insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Acme Labs', true, now(), now())""", maker, who.tenantId());
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, manufacturer_id, hsn_code, pack_type,
                                      pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, 'Feverfix 500', 'Paracetamol 500 mg', ?, '30049099', 'STRIP', 10, 'Strip of 10',
                            true, now(), now())""", shop.item(), who.tenantId(), maker);
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                    values (?, ?, ?, '8901234567890', 'EAN13', now(), now())""", Uuids.v7(), who.tenantId(),
                    shop.item());
            for (Object[] b : new Object[][] { { shop.early(), "EARLY", today.plusDays(200) },
                    { shop.late(), "LATE", today.plusDays(500) } }) {
                jdbc.update("""
                        insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status,
                                           created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, 112, 'ACTIVE', now(), now())""", b[0], who.tenantId(),
                        shop.branch(), shop.item(), b[1], b[2]);
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, 100000, now(), now())""", b[0], who.tenantId(), shop.branch());
            }
            return null;
        });
        String from = start.toString();
        String rate = JsonPath.read(send(who.bearer(), "/api/v1/tax-rates",
                "{\"rate\":\"12.00\",\"validFrom\":\"" + from + "\"}", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(who.bearer(), "/api/v1/hsn-rates",
                "{\"hsn\":\"30049099\",\"taxRateId\":\"" + rate + "\",\"validFrom\":\"" + from + "\"}", null)
                .andExpect(status().isCreated());
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"INV\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"INV\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        return shop;
    }
}
