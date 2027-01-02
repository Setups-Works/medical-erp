package com.setupsworks.marunthagam.modules.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Approval workflows (/admin/approvals?type=purchase, PLT-19) on PostgreSQL 17: the rule is off until the owner switches it on;
 * a purchase order above the value can't be issued until someone else approves it; the request is kept when the issue is
 * refused; a person can't approve their own request; a rejected order can be asked about again; requests can be withdrawn;
 * rules are validated and versioned; another business sees nothing and the permissions hold. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ApprovalIntegrationTest {

    private static final String BASE = "/api/v1/approvals";
    private static final String PO = "/api/v1/purchase-orders";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    private record World(SignedUp owner, UUID supplier, UUID item, String approver) {
    }

    private World world(String label) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, label, "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "P");
        return new World(owner, party(owner, "SUPPLIER", "Test Wholesaler", true), item(owner, "Test Paracetamol 500", true), staff(owner, "BRANCH_MANAGER", books.branch()));
    }

    private void rule(World w, boolean enabled, String threshold, int version) throws Exception {
        mvc.perform(put(BASE + "/rules/PURCHASE").header("Authorization", w.owner().bearer()).header("If-Match", "\"" + version + "\"").contentType(JSON)
                .content("{\"enabled\":%s,\"threshold\":\"%s\",\"allowSelfApproval\":false}".formatted(enabled, threshold))).andExpect(status().isOk());
    }

    private ResultActions issue(String bearer, String id) throws Exception {
        return mvc.perform(post(PO + "/" + id + "/issue").header("Authorization", bearer).header("If-Match", "\"0\""));
    }

    private ResultActions get1(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private ResultActions decide(String bearer, String id, String verb, int version, String note) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/" + verb).header("Authorization", bearer).header("If-Match", "\"" + version + "\"").contentType(JSON)
                .content("{\"note\":\"%s\"}".formatted(note)));
    }

    private long count(SignedUp who, String sql) {
        Number n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Number.class));
        return n == null ? 0 : n.longValue();
    }

    /** ADM-19: a sensitive setting is saved only once someone else approved that exact change, and an approval works once. */
    @Test
    void aSettingChangeNeedsASecondPersonOnceTheRuleIsOn() throws Exception {
        World w = world("apsetting");
        addPriceList(w, "Free list").andExpect(status().is2xxSuccessful());          // the rule is off
        mvc.perform(put(BASE + "/rules/SETTING_PRICE").header("Authorization", w.owner().bearer()).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":true,\"allowSelfApproval\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.amountBased").value(false));

        addPriceList(w, "Hospital list").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_SETTING_REQUIRED"));
        addPriceList(w, "Hospital list").andExpect(status().isConflict());            // asking again makes no second request
        assertThat(count(w.owner(), "select count(*) from price_list where name = 'Hospital list'")).isZero();
        String list = get1(w.owner().bearer(), BASE + "?type=SETTING_PRICE").andExpect(jsonPath("$.totalItems").value(1)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(list, "$.items[0].id");
        decide(w.owner().bearer(), id, "approve", 0, "ok").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("APPROVAL_SELF_DECISION"));
        decide(w.approver(), id, "approve", 0, "Agreed").andExpect(status().isOk());

        addPriceList(w, "Another list").andExpect(status().isConflict());             // approved for the other change only
        addPriceList(w, "Hospital list").andExpect(status().is2xxSuccessful());
        assertThat(count(w.owner(), "select count(*) from approval_request where used_at is not null")).isEqualTo(1);

        SignedUp other = CrossTenantSupport.signUp(mvc, "apsettingother", "items-terms");
        get1(other.bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        assertThat(count(other, "select count(*) from approval_rule")).isZero();
    }

    private ResultActions addPriceList(World w, String name) throws Exception {
        return mvc.perform(post("/api/v1/price-lists").header("Authorization", w.owner().bearer()).contentType(JSON).content("{\"name\":\"%s\"}".formatted(name)));
    }

    @Test
    void anOrderAboveTheValueWaitsForSomeoneElseAndIsIssuedOnceApproved() throws Exception {
        World w = world("apmain");
        String small = createOrder(w.owner(), w.supplier(), line(w.item(), "10", "5"));      // 50
        String big = createOrder(w.owner(), w.supplier(), line(w.item(), "100", "20"));      // 2000
        // The rule is off until switched on: the big order issues like any other.
        String other = createOrder(w.owner(), w.supplier(), line(w.item(), "100", "20"));
        issue(w.owner().bearer(), other).andExpect(status().isOk());
        get1(w.owner().bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        get1(w.owner().bearer(), BASE + "/options").andExpect(jsonPath("$.rules[0].enabled").value(false)).andExpect(jsonPath("$.rules[0].version").value(0));

        rule(w, true, "1000", 0);
        issue(w.owner().bearer(), small).andExpect(status().isOk());          // not above the value
        issue(w.owner().bearer(), big).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_APPROVAL_REQUIRED"));
        assertThat(count(w.owner(), "select count(*) from purchase_order where status = 'DRAFT'")).isEqualTo(1);
        // The request was kept although the call was refused, and asking again doesn't make a second one.
        issue(w.owner().bearer(), big).andExpect(status().isConflict());
        String list = get1(w.owner().bearer(), BASE + "?type=PURCHASE").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.counts.PENDING").value(1))
                .andExpect(jsonPath("$.items[0].amount").value("2000.00")).andExpect(jsonPath("$.items[0].status").value("PENDING")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(list, "$.items[0].id");
        get1(w.owner().bearer(), BASE + "/" + id).andExpect(jsonPath("$.canDecide").value(false)).andExpect(jsonPath("$.entityNo").value(org.hamcrest.Matchers.startsWith("P")));
        // The person who asked can't decide it; another approver can (and sees it in their notices).
        decide(w.owner().bearer(), id, "approve", 0, "ok").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("APPROVAL_SELF_DECISION"));
        get1(w.approver(), BASE + "/" + id).andExpect(jsonPath("$.canDecide").value(true));
        decide(w.approver(), id, "approve", 5, "ok").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        decide(w.approver(), id, "approve", 0, "Within this month's budget").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decisionNote").value("Within this month's budget"));
        decide(w.approver(), id, "approve", 1, "again").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_NOT_PENDING"));
        issue(w.owner().bearer(), big).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ISSUED"));
        assertThat(count(w.owner(), "select count(*) from approval_request")).isEqualTo(1);
        assertThat(count(w.owner(), "select count(*) from audit_log where entity_type = 'APPROVAL'")).isGreaterThanOrEqualTo(3);
        assertThat(count(w.owner(), "select count(*) from notification where kind = 'APPROVAL_REQUEST'")).isEqualTo(1);
        assertThat(count(w.owner(), "select count(*) from notification where kind = 'APPROVAL_DECISION'")).isEqualTo(1);
    }

    /** An approval is for what the approver saw: changing the draft withdraws it. */
    @Test
    void changingAnApprovedDraftNeedsANewApproval() throws Exception {
        World w = world("apedit");
        rule(w, true, "1000", 0);
        String id = createOrder(w.owner(), w.supplier(), line(w.item(), "100", "20"));      // 2000
        issue(w.owner().bearer(), id).andExpect(status().isConflict());
        String list = get1(w.owner().bearer(), BASE + "?type=PURCHASE").andReturn().getResponse().getContentAsString();
        decide(w.approver(), JsonPath.read(list, "$.items[0].id"), "approve", 0, "ok").andExpect(status().isOk());

        mvc.perform(put(PO + "/" + id).header("Authorization", w.owner().bearer()).header("If-Match", "\"0\"").contentType(JSON)
                .content(body(w.supplier(), null, null, null, line(w.item(), "1000", "20")))).andExpect(status().isOk());

        mvc.perform(post(PO + "/" + id + "/issue").header("Authorization", w.owner().bearer()).header("If-Match", "\"1\""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_APPROVAL_REQUIRED"));
        assertThat(count(w.owner(), "select count(*) from approval_request where status = 'CANCELLED'")).isEqualTo(1);
        assertThat(count(w.owner(), "select count(*) from approval_request where status = 'PENDING' and amount = 20000")).isEqualTo(1);
    }

    @Test
    void aRejectedOrderCanBeAskedAboutAgainAndARequestCanBeWithdrawn() throws Exception {
        World w = world("aprej");
        rule(w, true, "100", 0);
        String order = createOrder(w.owner(), w.supplier(), line(w.item(), "100", "20"));
        issue(w.owner().bearer(), order).andExpect(status().isConflict());
        String id = JsonPath.read(get1(w.owner().bearer(), BASE + "?status=PENDING").andReturn().getResponse().getContentAsString(), "$.items[0].id");
        decide(w.approver(), id, "reject", 0, "no").andExpect(status().isBadRequest());
        decide(w.approver(), id, "reject", 0, "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("APPROVAL_NOTE_REQUIRED"));
        decide(w.approver(), id, "reject", 0, "Too much for one order").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        issue(w.owner().bearer(), order).andExpect(status().isConflict());   // a new request
        get1(w.owner().bearer(), BASE + "?status=PENDING").andExpect(jsonPath("$.totalItems").value(1));
        get1(w.owner().bearer(), BASE + "?status=REJECTED").andExpect(jsonPath("$.totalItems").value(1));
        String id2 = JsonPath.read(get1(w.owner().bearer(), BASE + "?status=PENDING").andReturn().getResponse().getContentAsString(), "$.items[0].id");
        decide(w.owner().bearer(), id2, "cancel", 0, "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        issue(w.owner().bearer(), order).andExpect(status().isConflict());   // cancelled: a third request
        get1(w.owner().bearer(), BASE + "?q=P").andExpect(jsonPath("$.totalItems").value(3));
        get1(w.owner().bearer(), BASE + "?status=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("APPROVAL_STATUS_INVALID"));
        get1(w.owner().bearer(), BASE + "?type=NOPE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("APPROVAL_TYPE_INVALID"));
        // Decided on a day: the rejected one only, not the withdrawn one and not what waits; and only in its own business.
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        get1(w.owner().bearer(), BASE + "?decidedOn=" + today).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].decidedBy").isNotEmpty()).andExpect(jsonPath("$.items[0].decidedAt").isNotEmpty());
        get1(w.owner().bearer(), BASE + "?decidedOn=" + today.minusDays(1)).andExpect(jsonPath("$.totalItems").value(0));
        get1(w.owner().bearer(), BASE + "?decidedOn=today").andExpect(status().isBadRequest());
        get1(world("aprej2").owner().bearer(), BASE + "?decidedOn=" + today).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void rulesAreValidatedVersionedAndOnlyTheOwnerChangesThem() throws Exception {
        World w = world("aprule");
        String o = w.owner().bearer();
        mvc.perform(put(BASE + "/rules/PURCHASE").header("Authorization", o).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":true,\"threshold\":\"-5\"}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("APPROVAL_THRESHOLD_INVALID"));
        mvc.perform(put(BASE + "/rules/PURCHASE").header("Authorization", o).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":true,\"threshold\":\"1.234\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(BASE + "/rules/NOPE").header("Authorization", o).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":true,\"threshold\":\"5\"}")).andExpect(status().isNotFound());
        rule(w, true, "250.50", 0);
        get1(o, BASE + "/options").andExpect(jsonPath("$.rules[0].threshold").value("250.50")).andExpect(jsonPath("$.rules[0].enabled").value(true)).andExpect(jsonPath("$.canManageRules").value(true));
        mvc.perform(put(BASE + "/rules/PURCHASE").header("Authorization", o).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":false,\"threshold\":\"1\"}")).andExpect(status().isOk());
        mvc.perform(put(BASE + "/rules/PURCHASE").header("Authorization", o).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"enabled\":false,\"threshold\":\"1\"}")).andExpect(status().isConflict());
        // A branch manager approves but doesn't set the rules.
        mvc.perform(put(BASE + "/rules/PURCHASE").header("Authorization", w.approver()).header("If-Match", "\"1\"").contentType(JSON)
                .content("{\"enabled\":true,\"threshold\":\"1\"}")).andExpect(status().isForbidden());
        get1(w.approver(), BASE + "/options").andExpect(jsonPath("$.canDecide").value(true)).andExpect(jsonPath("$.canManageRules").value(false));
    }

    @Test
    void anotherBusinessAndTheWrongRolesSeeNothing() throws Exception {
        World w = world("apxt");
        World other = world("apxt2");
        rule(w, true, "100", 0);
        String order = createOrder(w.owner(), w.supplier(), line(w.item(), "100", "20"));
        issue(w.owner().bearer(), order).andExpect(status().isConflict());
        String id = JsonPath.read(get1(w.owner().bearer(), BASE).andReturn().getResponse().getContentAsString(), "$.items[0].id");
        get1(other.owner().bearer(), BASE + "/" + id).andExpect(status().isNotFound());
        get1(other.owner().bearer(), BASE).andExpect(jsonPath("$.totalItems").value(0));
        decide(other.owner().bearer(), id, "approve", 0, "x").andExpect(status().isNotFound());
        // The other business's own rule is off: its identical order issues freely.
        String theirs = createOrder(other.owner(), other.supplier(), line(other.item(), "100", "20"));
        issue(other.owner().bearer(), theirs).andExpect(status().isOk());
        String operator = staff(w.owner(), "BILLING_OPERATOR");
        // Counter staff may look, but see only what they asked themselves, and can't decide.
        get1(operator, BASE).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        get1(operator, BASE + "/" + id).andExpect(status().isNotFound());
        decide(operator, id, "approve", 0, "x").andExpect(status().isForbidden());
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
        String res = call(post(PO).contentType(JSON).content(body(supplier, null, null, null, lines)), who)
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
                "{\"branchId\":\"%s\",\"docType\":\"PO\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":4}"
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
