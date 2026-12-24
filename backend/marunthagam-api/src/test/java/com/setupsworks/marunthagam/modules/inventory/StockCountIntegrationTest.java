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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Physical stock count / cycle count (/inventory/audit, INV-09) on PostgreSQL 17: a count snapshots what the system holds, counts
 * are entered (and cleared), posting writes each difference as one COUNT ledger row applied to the balance as it is then (sales
 * made while counting stay valid), a difference that would take a balance below zero refuses the post and writes nothing, a
 * posted count is final, counting and posting are separate permissions, and another business sees nothing. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockCountIntegrationTest {

    private static final String BASE = "/api/v1/stock-counts";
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

    private record World(SignedUp owner, Books books, UUID itemA, UUID itemB) {
    }

    private World world(String label) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, label, "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "C");
        return new World(owner, books, item(owner, "Test Amoxicillin 250", true), item(owner, "Test Cetirizine 10", true));
    }

    private UUID stock(SignedUp who, UUID branch, UUID item, String batchNo, String qty, String cost) {
        UUID batch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate, landed_cost, created_at, updated_at)
                    values (?, ?, ?, ?, ?, current_date + 200, 50, ?::numeric, ?::numeric, now(), now())""", batch, who.tenantId(), branch, item, batchNo, cost, cost);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, ?::numeric, now(), now())", batch, who.tenantId(), branch, qty);
            return null;
        });
        return batch;
    }

    private String balance(SignedUp who, UUID batch) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject("select qty::text from stock_balance where batch_id = ?", String.class, batch));
    }

    private long count(SignedUp who, String sql) {
        Number n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Number.class));
        return n == null ? 0 : n.longValue();
    }

    private ResultActions send(String bearer, String url, String json) throws Exception {
        return mvc.perform(post(url).header("Authorization", bearer).contentType(JSON).content(json));
    }

    private ResultActions get1(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private ResultActions enter(String bearer, String id, int version, String entries) throws Exception {
        return mvc.perform(put(BASE + "/" + id + "/entries").header("Authorization", bearer).header("If-Match", "\"" + version + "\"").contentType(JSON).content("{\"entries\":" + entries + "}"));
    }

    private ResultActions act(String bearer, String id, String verb, int version, String json) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/" + verb).header("Authorization", bearer).header("If-Match", "\"" + version + "\"").contentType(JSON).content(json));
    }

    @Test
    void countingThenPostingWritesEachDifferenceAsOneCountRowOnTheBalanceAsItIsNow() throws Exception {
        World w = world("sctmain");
        SignedUp o = w.owner();
        UUID short1 = stock(o, w.books().branch(), w.itemA(), "A-1", "10", "30");
        UUID over = stock(o, w.books().branch(), w.itemA(), "A-2", "10", "30");
        UUID same = stock(o, w.books().branch(), w.itemB(), "B-1", "10", "4");
        UUID untouched = stock(o, w.books().branch(), w.itemB(), "B-2", "10", "4");
        stock(o, w.books().branch(), w.itemB(), "B-EMPTY", "0", "4");   // no stock: not on the count
        get1(o.bearer(), BASE + "/options").andExpect(jsonPath("$.branches.length()").value(1)).andExpect(jsonPath("$.canPost").value(true));

        String key = UUID.randomUUID().toString();
        String res = mvc.perform(post(BASE).header("Authorization", o.bearer()).header("Idempotency-Key", key).contentType(JSON)
                .content("{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"ALL\",\"notes\":\"Quarter end\"}")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COUNTING")).andExpect(jsonPath("$.lines.length()").value(4)).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("C")))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        mvc.perform(post(BASE).header("Authorization", o.bearer()).header("Idempotency-Key", key).contentType(JSON)
                .content("{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"ALL\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        assertThat(count(o, "select count(*) from stock_count")).isEqualTo(1);
        List<String> lineIds = JsonPath.read(res, "$.lines[*].id");
        List<String> batchNos = JsonPath.read(res, "$.lines[*].batchNo");
        String idOf = lineIds.get(batchNos.indexOf("A-1"));
        String idOver = lineIds.get(batchNos.indexOf("A-2"));
        String idSame = lineIds.get(batchNos.indexOf("B-1"));

        // Entries are checked; nothing posted yet.
        enter(o.bearer(), id, 0, "[{\"lineId\":\"" + idOf + "\",\"countedQty\":\"-1\"}]").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_QTY_INVALID"));
        enter(o.bearer(), id, 0, "[{\"lineId\":\"" + UUID.randomUUID() + "\",\"countedQty\":\"1\"}]").andExpect(status().isNotFound());
        enter(o.bearer(), id, 0, "[]").andExpect(status().isBadRequest());
        act(o.bearer(), id, "post", 0, "").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_NOTHING_COUNTED"));
        enter(o.bearer(), id, 0, "[{\"lineId\":\"" + idOf + "\",\"countedQty\":\"7\"},{\"lineId\":\"" + idOver + "\",\"countedQty\":\"12.5\"},{\"lineId\":\"" + idSame + "\",\"countedQty\":\"10\"}]")
                .andExpect(status().isOk()).andExpect(jsonPath("$.counted").value(3)).andExpect(jsonPath("$.differences").value(2))
                .andExpect(jsonPath("$.lines[?(@.batchNo=='A-1')].varianceQty").value(org.hamcrest.Matchers.contains("-3")))
                .andExpect(jsonPath("$.lines[?(@.batchNo=='A-1')].varianceValue").value(org.hamcrest.Matchers.contains("-90.00")))
                .andExpect(jsonPath("$.totalVarianceValue").value("-15.00"));
        assertThat(balance(o, short1)).startsWith("10");
        // A count entered wrongly is cleared (empty) and entered again.
        enter(o.bearer(), id, 1, "[{\"lineId\":\"" + idSame + "\",\"countedQty\":\"\"}]").andExpect(status().isOk()).andExpect(jsonPath("$.counted").value(2));
        enter(o.bearer(), id, 1, "[{\"lineId\":\"" + idSame + "\",\"countedQty\":\"10\"}]").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        enter(o.bearer(), id, 2, "[{\"lineId\":\"" + idSame + "\",\"countedQty\":\"10\"}]").andExpect(status().isOk());

        // A sale made while counting: the difference is applied to what the balance is now.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update stock_balance set qty = 8 where batch_id = ?", short1));
        act(o.bearer(), id, "post", 3, "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"));
        assertThat(balance(o, short1)).startsWith("5");       // 8 now, -3 counted short
        assertThat(balance(o, over)).startsWith("12.5");
        assertThat(balance(o, same)).startsWith("10");
        assertThat(balance(o, untouched)).startsWith("10");   // not counted: not adjusted
        assertThat(count(o, "select count(*) from inventory_movement where movement_type = 'COUNT' and source_id = '" + id + "'")).isEqualTo(2);
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'STOCK_COUNT'")).isEqualTo(2);
        // A posted count is final.
        act(o.bearer(), id, "post", 4, "").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_NOT_COUNTING"));
        enter(o.bearer(), id, 4, "[{\"lineId\":\"" + idSame + "\",\"countedQty\":\"1\"}]").andExpect(status().isConflict());
        act(o.bearer(), id, "cancel", 4, "{\"reason\":\"Changed my mind\"}").andExpect(status().isConflict());
        get1(o.bearer(), BASE + "?status=POSTED").andExpect(jsonPath("$.totalItems").value(1));
        get1(o.bearer(), BASE + "?status=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_STATUS_INVALID"));
    }

    @Test
    void aCycleCountCoversChosenMedicinesAndASaleBeyondTheDifferenceRefusesThePost() throws Exception {
        World w = world("sctcycle");
        SignedUp o = w.owner();
        UUID a = stock(o, w.books().branch(), w.itemA(), "A-1", "10", "30");
        stock(o, w.books().branch(), w.itemB(), "B-1", "10", "4");
        send(o.bearer(), BASE, "{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"ITEMS\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_ITEMS_INVALID"));
        send(o.bearer(), BASE, "{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"WEIRD\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_SCOPE_INVALID"));
        send(o.bearer(), BASE, "{\"branchId\":\"" + UUID.randomUUID() + "\",\"scope\":\"ALL\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_BRANCH_INVALID"));
        UUID nothing = item(o, "Test No Stock", true);
        send(o.bearer(), BASE, "{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"ITEMS\",\"itemIds\":[\"" + nothing + "\"]}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_COUNT_NOTHING_TO_COUNT"));
        String res = send(o.bearer(), BASE, "{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"ITEMS\",\"itemIds\":[\"" + w.itemA() + "\"]}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.scope").value("ITEMS")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        String line = JsonPath.read(res, "$.lines[0].id");
        enter(o.bearer(), id, 0, "[{\"lineId\":\"" + line + "\",\"countedQty\":\"4\"}]").andExpect(status().isOk());
        // 8 sold while counting: the shelf shows 4 against a snapshot of 10, so the difference of -6 would take the 2 left below zero.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update stock_balance set qty = 2 where batch_id = ?", a));
        act(o.bearer(), id, "post", 1, "").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_BALANCE_NEGATIVE"));
        assertThat(balance(o, a)).startsWith("2");
        assertThat(count(o, "select count(*) from inventory_movement where movement_type = 'COUNT'")).isZero();
        get1(o.bearer(), BASE + "/" + id).andExpect(jsonPath("$.status").value("COUNTING"));
        // Cancelling changes no stock.
        act(o.bearer(), id, "cancel", 1, "{\"reason\":\"no\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_REASON_INVALID"));
        act(o.bearer(), id, "cancel", 1, "{\"reason\":\"Counted the wrong shelf\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(balance(o, a)).startsWith("2");
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothingAndCountingIsNotPosting() throws Exception {
        World w = world("sctxt");
        World other = world("sctxt2");
        stock(w.owner(), w.books().branch(), w.itemA(), "A-1", "10", "30");
        String res = send(w.owner().bearer(), BASE, "{\"branchId\":\"" + w.books().branch() + "\",\"scope\":\"ALL\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        String line = JsonPath.read(res, "$.lines[0].id");
        get1(other.owner().bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        get1(other.owner().bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        enter(other.owner().bearer(), id, 0, "[{\"lineId\":\"" + line + "\",\"countedQty\":\"1\"}]").andExpect(status().isNotFound());
        act(other.owner().bearer(), id, "post", 0, "").andExpect(status().isNotFound());
        // A pharmacist at the branch may count but not post; a billing operator may do neither.
        String pharmacist = staff(w.owner(), "PHARMACIST", w.books().branch());
        get1(pharmacist, BASE).andExpect(status().isOk());
        enter(pharmacist, id, 0, "[{\"lineId\":\"" + line + "\",\"countedQty\":\"9\"}]").andExpect(status().isOk());
        act(pharmacist, id, "post", 1, "").andExpect(status().isForbidden());
        String operator = staff(w.owner(), "BILLING_OPERATOR", w.books().branch());
        get1(operator, BASE).andExpect(status().isForbidden());
        // A manager who works at another branch can look but not count or post here.
        UUID second = branch(w.owner(), w.books().company(), "Second shop", "SEC");
        String manager = staff(w.owner(), "BRANCH_MANAGER", second);
        get1(manager, BASE + "/" + id).andExpect(status().isOk());
        enter(manager, id, 1, "[{\"lineId\":\"" + line + "\",\"countedQty\":\"8\"}]").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_COUNT_BRANCH_INVALID"));
        act(manager, id, "post", 1, "").andExpect(status().isBadRequest());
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
                "{\"branchId\":\"%s\",\"docType\":\"SC\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":4}"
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
