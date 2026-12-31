package com.setupsworks.marunthagam.modules.inventory;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stock inward / outward vouchers (/inventory/stock-vouchers, IJX-01) on PostgreSQL 17: free goods and samples come in as a new
 * batch, samples go out of an existing one, both only as ledger rows; refusals write nothing; a reversal writes opposite rows and
 * an inward one is refused once its stock is used; replays return the same voucher; another business sees nothing and the
 * permissions hold. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockVoucherIntegrationTest {

    private static final String BASE = "/api/v1/stock-vouchers";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    Clock clock;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    private record World(SignedUp owner, Books books, UUID item) {
    }

    private World world(String label) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, label, "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "S");
        return new World(owner, books, item(owner, "Test Vitamin Syrup", true));
    }

    private static String inLine(UUID item, String batchNo, String expiry, String mrp, String cost, String qty) {
        return "{\"itemId\":\"%s\",\"batchNo\":\"%s\",\"expiry\":\"%s\",\"mrp\":\"%s\",\"unitCost\":%s,\"qty\":\"%s\"}"
                .formatted(item, batchNo, expiry, mrp, cost == null ? "null" : "\"" + cost + "\"", qty);
    }

    private static String voucher(UUID branch, String dir, String reason, String... lines) {
        return "{\"branchId\":\"%s\",\"direction\":\"%s\",\"reasonCode\":\"%s\",\"partyName\":\"Test Pharma Co\",\"reference\":\"REF-1\",\"lines\":[%s]}"
                .formatted(branch, dir, reason, String.join(",", lines));
    }

    private String future(int days) {
        return LocalDate.now(clock).plusDays(days).toString();
    }

    private ResultActions send(SignedUp who, String url, String json, UUID key) throws Exception {
        var req = post(url).header("Authorization", who.bearer()).contentType(JSON).content(json);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private ResultActions get1(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private long count(SignedUp who, String sql) {
        Number n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Number.class));
        return n == null ? 0 : n.longValue();
    }

    private String onHand(SignedUp who, UUID item) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select coalesce(sum(s.qty), 0)::text from stock_balance s join batch b on b.id = s.batch_id where b.item_id = ?", String.class, item));
    }

    @Test
    void freeGoodsComeInAsANewBatchAndSamplesGoOutOfItBothAsLedgerRows() throws Exception {
        World w = world("svmain");
        SignedUp o = w.owner();
        UUID key = UUID.randomUUID();
        get1(o.bearer(), BASE + "/options").andExpect(jsonPath("$.inReasons.length()").value(3)).andExpect(jsonPath("$.outReasons.length()").value(3))
                .andExpect(jsonPath("$.canManage").value(true));

        String in = voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "FG-01", future(300), "50", null, "20"));
        String res = send(o, BASE, in, key).andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("S")))
                .andExpect(jsonPath("$.reasonLabel").value("Free goods from a company")).andExpect(jsonPath("$.lines[0].unitCost").value("0.0000"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        assertThat(onHand(o, w.item())).startsWith("20");
        assertThat(count(o, "select count(*) from inventory_movement where movement_type = 'VOUCHER_IN' and source_id = '" + id + "'")).isEqualTo(1);
        send(o, BASE, in, key).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));   // a replay is the same voucher
        assertThat(count(o, "select count(*) from stock_voucher")).isEqualTo(1);
        assertThat(onHand(o, w.item())).startsWith("20");

        // The same batch again joins the same stock; a second line for it on one voucher is refused.
        send(o, BASE, voucher(w.books().branch(), "IN", "SAMPLE_RECEIVED", inLine(w.item(), "FG-01", future(300), "50", "0", "5"), inLine(w.item(), "FG-01", future(300), "50", "0", "1")), null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_DUPLICATE_BATCH"));
        assertThat(onHand(o, w.item())).startsWith("20");
        assertThat(count(o, "select count(*) from stock_voucher")).isEqualTo(1);

        // Refusals write nothing.
        send(o, BASE, voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "OLD", "2020-01-01", "50", null, "1")), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_EXPIRED"));
        send(o, BASE, voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "Z", future(30), "50", null, "0")), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_NUMBER_INVALID"));
        send(o, BASE, voucher(w.books().branch(), "IN", "SAMPLE_GIVEN", inLine(w.item(), "Z", future(30), "50", null, "1")), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_REASON_INVALID"));
        send(o, BASE, voucher(w.books().branch(), "SIDEWAYS", "FREE_GOODS"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_DIRECTION_INVALID"));
        send(o, BASE, voucher(w.books().branch(), "IN", "FREE_GOODS"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_LINES_REQUIRED"));
        UUID inactive = item(o, "Test Retired Tonic", false);
        send(o, BASE, voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(inactive, "R1", future(30), "10", null, "1")), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_ITEM_INACTIVE"));
        assertThat(count(o, "select count(*) from stock_voucher")).isEqualTo(1);

        // Outward: samples given from that batch.
        UUID batch = TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select id from batch where item_id = ?", UUID.class, w.item()));
        String out = "{\"branchId\":\"" + w.books().branch() + "\",\"direction\":\"OUT\",\"reasonCode\":\"SAMPLE_GIVEN\",\"lines\":[{\"batchId\":\"" + batch + "\",\"qty\":\"5\"}]}";
        String outRes = send(o, BASE, out, null).andExpect(status().isCreated()).andExpect(jsonPath("$.lines[0].batchNo").value("FG-01")).andReturn().getResponse().getContentAsString();
        String outId = JsonPath.read(outRes, "$.id");
        assertThat(onHand(o, w.item())).startsWith("15");
        assertThat(count(o, "select count(*) from inventory_movement where movement_type = 'VOUCHER_OUT' and source_id = '" + outId + "'")).isEqualTo(1);
        send(o, BASE, out.replace("\"5\"", "\"100\""), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_INSUFFICIENT_STOCK"));
        assertThat(onHand(o, w.item())).startsWith("15");
        assertThat(count(o, "select count(*) from stock_voucher")).isEqualTo(2);
        send(o, BASE, out.replace(batch.toString(), UUID.randomUUID().toString()), null).andExpect(status().isNotFound());
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set status = 'BLOCKED' where id = ?", batch));
        send(o, BASE, out, null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_BATCH_NOT_USABLE"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update batch set status = 'ACTIVE' where id = ?", batch));

        // List, filters and detail.
        get1(o.bearer(), BASE).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].direction").value("OUT"));
        get1(o.bearer(), BASE + "?direction=IN&q=test pharma").andExpect(jsonPath("$.totalItems").value(1));
        get1(o.bearer(), BASE + "?direction=UP").andExpect(status().isBadRequest());
        get1(o.bearer(), BASE + "?status=NOPE").andExpect(status().isBadRequest());
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'STOCK_VOUCHER'")).isEqualTo(2);

        // Reversal: the outward one gives its stock back; the inward one is refused while its stock is used, and allowed once it is whole.
        mvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON).content("{\"reason\":\"Wrong batch\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_STOCK_ALREADY_USED"));
        assertThat(onHand(o, w.item())).startsWith("15");
        mvc.perform(post(BASE + "/" + outId + "/reverse").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_REASON_TEXT_INVALID"));
        mvc.perform(post(BASE + "/" + outId + "/reverse").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON).content("{\"reason\":\"Given by mistake\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
        assertThat(onHand(o, w.item())).startsWith("20");
        mvc.perform(post(BASE + "/" + outId + "/reverse").header("Authorization", o.bearer()).header("If-Match", "\"1\"").contentType(JSON).content("{\"reason\":\"Again\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_NOT_POSTED"));
        mvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON).content("{\"reason\":\"Wrong batch\"}"))
                .andExpect(status().isOk());
        assertThat(onHand(o, w.item())).startsWith("0");
        // The ledger is only ever added to: 2 in-rows and 2 out-rows for the two vouchers.
        assertThat(count(o, "select count(*) from inventory_movement where source_type = 'STOCK_VOUCHER'")).isEqualTo(4);
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothing() throws Exception {
        World w = world("svxt");
        World other = world("svxt2");
        String res = send(w.owner(), BASE, voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "X-1", future(100), "10", null, "3")), null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        get1(other.owner().bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        get1(other.owner().bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", other.owner().bearer()).header("If-Match", "\"0\"").contentType(JSON).content("{\"reason\":\"Not yours\"}"))
                .andExpect(status().isNotFound());
        // Another business's branch can't be used.
        send(w.owner(), BASE, voucher(other.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "X-2", future(100), "10", null, "1")), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_BRANCH_INVALID"));
        String operator = staff(w.owner(), "BILLING_OPERATOR", w.books().branch());
        get1(operator, BASE).andExpect(status().isForbidden());
        mvc.perform(post(BASE).header("Authorization", operator).contentType(JSON).content(voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "X-3", future(100), "10", null, "1"))))
                .andExpect(status().isForbidden());
        // A manager at another branch can see but not post at this one.
        UUID second = branch(w.owner(), w.books().company(), "Second shop", "SEC");
        String manager = staff(w.owner(), "BRANCH_MANAGER", second);
        get1(manager, BASE).andExpect(status().isOk());
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON).content(voucher(w.books().branch(), "IN", "FREE_GOODS", inLine(w.item(), "X-4", future(100), "10", null, "1"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_VOUCHER_BRANCH_INVALID"));
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String line(UUID item, String qty, String rate) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"rate\":\"%s\"}".formatted(item, qty, rate);
    }

    private static String body(UUID supplier, String branch, String expected, String notes, String... lines) {
        StringBuilder sb = new StringBuilder("{\"supplierId\":\"").append(supplier).append('"');
        if (branch != null) {
            sb.append(",\"branchId\":\"").append(branch).append('"');
        }
        if (expected != null) {
            sb.append(",\"expectedDate\":\"").append(expected).append('"');
        }
        if (notes != null) {
            sb.append(",\"notes\":\"").append(notes).append('"');
        }
        return sb.append(",\"lines\":[").append(String.join(",", lines)).append("]}").toString();
    }

    private String createOrder(SignedUp who, UUID supplier, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(supplier, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'PURCHASE_ORDER'");
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void assertRejected(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** The owner sets the series up through the real endpoint (PLT-05), like a pharmacy would. */
    private String series(SignedUp owner, UUID branch, UUID fy, String prefix) throws Exception {
        String res = call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"SV\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":4}"
                        .formatted(branch, fy, prefix)), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company());
            // A two-year span around today so the test does not depend on the date it runs.
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID branch(SignedUp who, UUID company, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, name, code));
        return id;
    }

    private UUID party(SignedUp who, String type, String name, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?)""", id, who.tenantId(), type, name, active, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), name, active));
        return id;
    }

    /** A staff account with the role, working at the given branches (none: at no branch). Returns its bearer. */
    private String staff(SignedUp owner, String role, UUID... branches) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(
                owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role),
                Instant.now())));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            for (UUID b : List.of(branches)) {
                jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                        user.getId(), owner.tenantId(), b);
            }
            return null;
        });
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
