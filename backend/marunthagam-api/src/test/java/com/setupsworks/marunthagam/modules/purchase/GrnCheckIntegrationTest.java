package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * GRN check-in (WHS-19, /wholesale/dispatch/check, GRN tab) on PostgreSQL 17: several checkers scan a goods received note
 * with a rack per scan, mismatches block completing, permissions, the database CHECKs and another tenant's data.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class GrnCheckIntegrationTest {

    private static final String CHECKS = "/api/v1/grn-checks";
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

    private record World(SignedUp owner, UUID company, UUID branch, UUID fy, UUID supplier, UUID amox, UUID cetri) {
    }

    @Test
    void checkersScanTheGrnOntoRacksAndOnlyAFullMatchCompletes() throws Exception {
        World w = world("grn-check");
        barcode(w, w.amox(), "AMOX-250");
        barcode(w, w.cetri(), "CETRI-10");
        rack(w, w.branch(), "A-1", true);
        rack(w, w.branch(), "B-2", true);
        rack(w, w.branch(), "OLD-9", false);
        // Amox B1: received 10 + free 2 - damaged 3 = 9 to shelve. Cetri C1: 5. All damaged line D1: nothing to shelve.
        UUID grn = grn(w, w.branch(), "DRAFT", line(w.amox(), "B1", "10", "2", "3", 1), line(w.cetri(), "C1", "5", "0", "0", 2),
                line(w.amox(), "D1", "4", "0", "4", 3));
        SignedUp owner = w.owner();

        call(get(CHECKS + "/by-receipt/" + grn), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_NOT_FOUND"));
        String started = call(post(CHECKS + "/by-receipt/" + grn), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.allMatch").value(false))
                .andExpect(jsonPath("$.rows.length()").value(2)).andExpect(jsonPath("$.rows[0].expected").value("9.000"))
                .andExpect(jsonPath("$.rows[0].outcome").value("SHORT"))
                .andExpect(jsonPath("$.racks.length()").value(2)).andExpect(jsonPath("$.racks[0].code").value("A-1"))
                .andReturn().getResponse().getContentAsString();
        String check = JsonPath.read(started, "$.id");
        call(post(CHECKS + "/by-receipt/" + grn), owner).andExpect(jsonPath("$.id").value(check));
        call(get(CHECKS + "/by-receipt/" + grn), owner).andExpect(jsonPath("$.id").value(check));
        call(get(CHECKS + "?status=OPEN"), owner).andExpect(jsonPath("$.items.length()").value(1));
        call(get(CHECKS + "?status=COMPLETED"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(CHECKS + "?status=NOPE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_STATUS_INVALID"));

        scan(owner, check, "AMOX-250", "B1", "5", "a-1").andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("SHORT"));
        String over = scan(owner, check, "AMOX-250", "b1", "6", "B-2").andExpect(jsonPath("$.outcome").value("OVER"))
                .andReturn().getResponse().getContentAsString();
        String overScan = JsonPath.read(over, "$.scan.id");
        scan(owner, check, "CETRI-10", "C1", "5", "A-1").andExpect(jsonPath("$.outcome").value("MATCH"));
        String unexpected = scan(owner, check, "CETRI-10", "C9", "1", "A-1").andExpect(jsonPath("$.outcome").value("UNEXPECTED"))
                .andReturn().getResponse().getContentAsString();
        String unexpectedScan = JsonPath.read(unexpected, "$.scan.id");

        long version = version(owner, check);
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + version + "\""), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_MISMATCH"));
        call(delete(CHECKS + "/" + check + "/scans/" + overScan), owner).andExpect(status().isOk());
        call(delete(CHECKS + "/" + check + "/scans/" + unexpectedScan), owner).andExpect(status().isOk());
        scan(owner, check, "AMOX-250", "B1", "4", "B-2").andExpect(jsonPath("$.outcome").value("MATCH"))
                .andExpect(jsonPath("$.check.rows[0].racks.length()").value(2));

        // Field rules and unknowns.
        scan(owner, check, "NOPE-1", "B1", "1", "A-1").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_ITEM_NOT_FOUND"));
        scan(owner, check, "AMOX-250", "B1", "1", "NO-SUCH").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_RACK_UNKNOWN"));
        scan(owner, check, "AMOX-250", "B1", "1", "OLD-9").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_RACK_UNKNOWN")); // inactive rack
        scan(owner, check, "AMOX-250", "B1", "0", "A-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_QTY_INVALID"));
        scan(owner, check, "AMOX-250", "B1", "1.2345", "A-1").andExpect(status().isBadRequest());
        call(post(CHECKS + "/" + check + "/scans").contentType(JSON).content("{\"code\":\"\",\"batchNo\":\"\",\"rackCode\":\"\"}"),
                owner).andExpect(status().isBadRequest());

        // Completing needs the current version.
        call(post(CHECKS + "/" + check + "/complete"), owner).andExpect(status().isPreconditionRequired());
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + (version(owner, check) + 5) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + version(owner, check) + "\""), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.allMatch").value(true)).andExpect(jsonPath("$.racks.length()").value(0))
                .andExpect(jsonPath("$.checkers.length()").value(1));
        // A completed check is closed.
        scan(owner, check, "AMOX-250", "B1", "1", "A-1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_CLOSED"));
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"" + version(owner, check) + "\""), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_CLOSED"));
        // and the note it was checked against is fixed.
        String receipt = JsonPath.read(call(get(CHECKS + "/" + check), owner).andReturn().getResponse().getContentAsString(), "$.receiptId");
        call(put("/api/v1/goods-receipts/" + receipt).header("If-Match", "\"0\"").contentType(JSON).content(("""
                {"supplierId":"%s","lines":[{"itemId":"%s","batchNo":"B1","expiryDate":"2099-01-01","mrp":"10","receivedQty":"1"}]}""")
                .formatted(w.supplier(), w.amox())), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOT_EDITABLE"));
        call(get(CHECKS + "?status=COMPLETED"), owner).andExpect(jsonPath("$.items.length()").value(1));

        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'GRN_CHECK'")).isGreaterThanOrEqualTo(8);
    }

    @Test
    void onlyAnOpenGrnAtYourBranchCanBeCheckedAndOnlyOwnScansCanBeRemoved() throws Exception {
        World w = world("grn-check-rules");
        barcode(w, w.amox(), "AMOX-250");
        rack(w, w.branch(), "A-1", true);
        UUID grn = grn(w, w.branch(), "DRAFT", line(w.amox(), "B1", "3", "0", "0", 1));
        UUID cancelled = grn(w, w.branch(), "CANCELLED", line(w.amox(), "B1", "3", "0", "0", 1));
        UUID otherBranch = branch(w, "Second shop", "SEC");
        UUID elsewhere = grn(w, otherBranch, "DRAFT", line(w.amox(), "B1", "3", "0", "0", 1));
        SignedUp owner = w.owner();

        call(post(CHECKS + "/by-receipt/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOT_FOUND"));
        call(post(CHECKS + "/by-receipt/" + cancelled), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_NOT_OPEN"));
        call(get(CHECKS + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_NOT_FOUND"));

        String check = JsonPath.read(call(post(CHECKS + "/by-receipt/" + grn), owner).andReturn().getResponse().getContentAsString(),
                "$.id");
        // A storekeeper who works at the first branch only.
        String clerkToken = staff(owner, "INVENTORY_MANAGER", w.branch());
        call(post(CHECKS + "/by-receipt/" + elsewhere).header("Authorization", clerkToken)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_BRANCH_INVALID"));
        String ownerScan = JsonPath.read(scan(owner, check, "AMOX-250", "B1", "1", "A-1").andReturn().getResponse().getContentAsString(),
                "$.scan.id");
        String clerkScanBody = mvc.perform(post(CHECKS + "/" + check + "/scans").header("Authorization", clerkToken)
                .contentType(JSON).content("{\"code\":\"AMOX-250\",\"batchNo\":\"B1\",\"rackCode\":\"A-1\",\"qty\":\"1\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String clerkScan = JsonPath.read(clerkScanBody, "$.scan.id");
        // The clerk holds grn.manage (INVENTORY_MANAGER), so may remove another's scan; a plain viewer may not scan.
        mvc.perform(delete(CHECKS + "/" + check + "/scans/" + ownerScan).header("Authorization", clerkToken)).andExpect(status().isOk());
        call(delete(CHECKS + "/" + check + "/scans/" + clerkScan), owner).andExpect(status().isOk());
        call(delete(CHECKS + "/" + check + "/scans/" + clerkScan), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHECK_SCAN_NOT_FOUND"));
        String noRoleToken = staff(owner, "CASHIER", w.branch());
        mvc.perform(post(CHECKS + "/" + check + "/scans").header("Authorization", noRoleToken).contentType(JSON)
                .content("{\"code\":\"AMOX-250\",\"batchNo\":\"B1\",\"rackCode\":\"A-1\"}")).andExpect(status().isForbidden());
        mvc.perform(get(CHECKS + "/" + check).header("Authorization", noRoleToken)).andExpect(status().isForbidden());
    }

    @Test
    void theDatabaseRefusesARackOfAnotherBranchAndAnEmptyBatch() throws Exception {
        World w = world("grn-check-db");
        barcode(w, w.amox(), "AMOX-250");
        UUID otherBranch = branch(w, "Second shop", "SEC");
        UUID rackElsewhere = rack(w, otherBranch, "Z-1", true);
        UUID grn = grn(w, w.branch(), "DRAFT", line(w.amox(), "B1", "3", "0", "0", 1));
        String check = JsonPath.read(call(post(CHECKS + "/by-receipt/" + grn), w.owner()).andReturn().getResponse().getContentAsString(),
                "$.id");
        assertThatThrownBy(() -> TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> jdbc.update("""
                insert into grn_check_scan (id, tenant_id, branch_id, check_id, item_id, batch_no, qty, rack_id, scanned_by,
                                            scanned_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'B1', 1, ?, ?, now(), now(), now())""", Uuids.v7(), w.owner().tenantId(), w.branch(),
                UUID.fromString(check), w.amox(), rackElsewhere, w.owner().userId())))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> jdbc.update("""
                insert into grn_check_scan (id, tenant_id, branch_id, check_id, item_id, batch_no, qty, rack_id, scanned_by,
                                            scanned_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ' ', 1, (select id from rack where tenant_id = ? limit 1), ?, now(), now(), now())""",
                Uuids.v7(), w.owner().tenantId(), otherBranch, UUID.fromString(check), w.amox(), w.owner().tenantId(),
                w.owner().userId()))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anotherTenantCannotSeeOrScanTheCheck() throws Exception {
        World w = world("grn-check-a");
        barcode(w, w.amox(), "AMOX-250");
        rack(w, w.branch(), "A-1", true);
        UUID grn = grn(w, w.branch(), "DRAFT", line(w.amox(), "B1", "3", "0", "0", 1));
        String check = JsonPath.read(call(post(CHECKS + "/by-receipt/" + grn), w.owner()).andReturn().getResponse().getContentAsString(),
                "$.id");
        SignedUp other = CrossTenantSupport.signUp(mvc, "grn-check-b", "items-terms");

        call(get(CHECKS + "/" + check), other).andExpect(status().isNotFound());
        call(get(CHECKS + "/by-receipt/" + grn), other).andExpect(status().isNotFound());
        call(post(CHECKS + "/by-receipt/" + grn), other).andExpect(status().isNotFound());
        scan(other, check, "AMOX-250", "B1", "1", "A-1").andExpect(status().isNotFound());
        call(post(CHECKS + "/" + check + "/complete").header("If-Match", "\"0\""), other).andExpect(status().isNotFound());
        call(get(CHECKS), other).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions call(MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req);
    }

    private ResultActions scan(SignedUp who, String check, String code, String batch, String qty, String rack) throws Exception {
        return call(post(CHECKS + "/" + check + "/scans").contentType(JSON)
                .content("{\"code\":\"%s\",\"batchNo\":\"%s\",\"qty\":\"%s\",\"rackCode\":\"%s\"}".formatted(code, batch, qty, rack)), who);
    }

    private long version(SignedUp who, String check) throws Exception {
        return ((Number) JsonPath.read(call(get(CHECKS + "/" + check), who).andReturn().getResponse().getContentAsString(),
                "$.version")).longValue();
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private record GrnLine(UUID item, String batch, String received, String free, String damaged, int no) {
    }

    private static GrnLine line(UUID item, String batch, String received, String free, String damaged, int no) {
        return new GrnLine(item, batch, received, free, damaged, no);
    }

    private World world(String slug) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, slug, "items-terms");
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID supplier = Uuids.v7();
        UUID amox = Uuids.v7();
        UUID cetri = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, owner.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, owner.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    fy, owner.tenantId(), company);
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) "
                    + "values (?, ?, 'SUPPLIER', 'Alpha Distributors', true, now(), now())", supplier, owner.tenantId());
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Amoxicillin 250', true, now(), now())",
                    amox, owner.tenantId());
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Cetirizine 10', true, now(), now())",
                    cetri, owner.tenantId());
            return null;
        });
        return new World(owner, company, branch, fy, supplier, amox, cetri);
    }

    private UUID branch(World w, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, w.owner().tenantId(), w.company(), name, code));
        return id;
    }

    private void barcode(World w, UUID item, String code) {
        TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> jdbc.update("""
                insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                values (?, ?, ?, ?, 'OTHER', now(), now())""", Uuids.v7(), w.owner().tenantId(), item, code));
    }

    private UUID rack(World w, UUID branch, String code, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> jdbc.update("""
                insert into rack (id, tenant_id, branch_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, now(), now())""", id, w.owner().tenantId(), branch, code, "Rack " + code, active));
        return id;
    }

    private UUID grn(World w, UUID branch, String status, GrnLine... lines) {
        UUID id = Uuids.v7();
        String docNo = "GRN/T/" + id.toString().substring(24);
        TenantContext.callAs(w.owner().tenantId(), w.owner().userId(), () -> {
            jdbc.update("""
                    insert into goods_receipt (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, status,
                                               cancelled_at, cancel_reason, created_at, updated_at)
                    values (?, ?, ?, ?, ?, current_date, ?, ?, case when ? = 'CANCELLED' then now() end,
                            case when ? = 'CANCELLED' then 'Test' end, now(), now())""",
                    id, w.owner().tenantId(), branch, w.fy(), docNo, w.supplier(), status, status, status);
            for (GrnLine l : lines) {
                jdbc.update("""
                        insert into goods_receipt_line (id, tenant_id, receipt_id, line_no, item_id, batch_no, expiry_date,
                                                        mrp, received_qty, free_qty, damaged_qty, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, current_date + 400, 10, ?::numeric, ?::numeric, ?::numeric, now(), now())""",
                        Uuids.v7(), w.owner().tenantId(), id, l.no(), l.item(), l.batch(), l.received(), l.free(), l.damaged());
            }
            return null;
        });
        return id;
    }

    /** A staff account with the role, working at the given branches. Returns its bearer. */
    private String staff(SignedUp owner, String role, UUID... branches) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(
                owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role),
                java.time.Instant.now())));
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
