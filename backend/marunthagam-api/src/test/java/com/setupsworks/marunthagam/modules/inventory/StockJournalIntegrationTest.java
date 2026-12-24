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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stock journal (IJX-02) on PostgreSQL 17: a repack moves stock only through the ledger, carries the cost, replays once,
 * reverses with opposite rows, and another business or a role without the permission sees nothing. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockJournalIntegrationTest {

    private static final String BASE = "/api/v1/stock-journals";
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
        series(owner, books.branch(), books.fy(), "J", "SJ");
        return new World(owner, books, item(owner, "Test Vitamin Syrup", true));
    }

    private String future(int days) {
        return LocalDate.now(clock).plusDays(days).toString();
    }

    private static String journal(UUID branch, UUID batch, String take, UUID item, String expiry, String qty) {
        return ("{\"branchId\":\"%s\",\"takes\":[{\"batchId\":\"%s\",\"qty\":\"%s\"}],"
                + "\"makes\":[{\"itemId\":\"%s\",\"batchNo\":\"LOOSE-1\",\"expiry\":\"%s\",\"mrp\":\"6\",\"qty\":\"%s\"}]}")
                .formatted(branch, batch, take, item, expiry, qty);
    }

    /** Ten packs, received through a stock voucher. */
    private UUID bulkBatch(World w) throws Exception {
        SignedUp o = w.owner();
        series(o, w.books().branch(), w.books().fy(), "V", "SV");
        send(o, "/api/v1/stock-vouchers", ("{\"branchId\":\"%s\",\"direction\":\"IN\",\"reasonCode\":\"FREE_GOODS\",\"lines\":"
                + "[{\"itemId\":\"%s\",\"batchNo\":\"BULK\",\"expiry\":\"%s\",\"mrp\":\"60\",\"unitCost\":\"30\",\"qty\":\"10\"}]}")
                .formatted(w.books().branch(), w.item(), future(200)), null).andExpect(status().isCreated());
        return TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select id from batch where item_id = ?", UUID.class, w.item()));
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
    void aRepackMovesStockThroughTheLedgerCarriesCostAndCanBeReversed() throws Exception {
        World w = world("sjmain");
        SignedUp o = w.owner();
        UUID bulk = bulkBatch(w);
        UUID loose = item(o, "Test Loose Tablet", true);
        String body = journal(w.books().branch(), bulk, "2", loose, future(200), "20");
        UUID key = UUID.randomUUID();
        String res = send(o, BASE, body, key).andExpect(status().isCreated()).andExpect(jsonPath("$.lines.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        send(o, BASE, body, key).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        assertThat(onHand(o, w.item())).startsWith("8");
        assertThat(onHand(o, loose)).startsWith("20");
        assertThat(count(o, "select count(*) from stock_journal_line where side = 'IN' and unit_cost = 3")).isEqualTo(1);
        assertThat(count(o, "select count(*) from inventory_movement where source_type = 'STOCK_JOURNAL'")).isEqualTo(2);
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'STOCK_JOURNAL'")).isEqualTo(1);

        send(o, BASE, journal(w.books().branch(), bulk, "100", loose, future(200), "1"), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_INSUFFICIENT_STOCK"));
        send(o, BASE, journal(w.books().branch(), bulk, "1", loose, future(201), "1"), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_JOURNAL_EXPIRY_INVALID"));
        assertThat(count(o, "select count(*) from stock_journal")).isEqualTo(1);

        mvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", o.bearer()).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"reason\":\"Wrong pack\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
        assertThat(onHand(o, w.item())).startsWith("10");
        assertThat(onHand(o, loose)).startsWith("0");
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothing() throws Exception {
        World w = world("sjxt");
        World other = world("sjxt2");
        UUID bulk = bulkBatch(w);
        String body = journal(w.books().branch(), bulk, "1", w.item(), future(100), "10");
        String res = send(w.owner(), BASE, body, null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        get1(other.owner().bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        get1(other.owner().bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        // Another business's batch can't be taken from.
        send(other.owner(), BASE, journal(other.books().branch(), bulk, "1", other.item(), future(100), "10"), null)
                .andExpect(status().isNotFound());
        get1(staff(w.owner(), "BILLING_OPERATOR", w.books().branch()), BASE).andExpect(status().isForbidden());
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    /** The owner sets the series up through the real endpoint (PLT-05), like a pharmacy would. */
    private String series(SignedUp owner, UUID branch, UUID fy, String prefix, String docType) throws Exception {
        String res = mvc.perform(post("/api/v1/number-series").header("Authorization", owner.bearer()).contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":4}"
                        .formatted(branch, docType, fy, prefix)))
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
