package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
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

import org.hamcrest.Matchers;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Merge purchase orders (/purchase/orders/merge, PUR-19) on PostgreSQL 17: pending order lines, one goods received note
 * for several orders (oldest filled first, damaged not counted), cancelling the note, every refusal, permissions and
 * another tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.purchase.grn.max-orders=3"
})
@AutoConfigureMockMvc
class MergePurchaseOrdersIntegrationTest {

    private static final String GRN = "/api/v1/goods-receipts";
    private static final String ORDERS = "/api/v1/purchase-orders";
    private static final String PENDING = "/api/v1/purchase-orders/pending-lines";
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

    @Test
    void receivesSeveralOrdersInOneNoteAndAnotherTenantSeesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "merge-main", "items-terms");
        Books books = books(owner);
        series(owner, books, "PO");
        series(owner, books, "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        UUID other = item(owner, "Paracetamol 500", true);

        String first = order(owner, alpha, true, orderLine(amox, "10"), orderLine(cetri, "5"));
        String second = order(owner, alpha, true, orderLine(amox, "8"));
        String betaOrder = order(owner, beta, true, orderLine(amox, "2"));
        String draft = order(owner, alpha, false, orderLine(amox, "1"));

        // Pending lines: issued orders only, per supplier, searchable by medicine.
        call(get(PENDING), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(4));
        call(get(PENDING + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].pendingQty").value("10.000"))
                .andExpect(jsonPath("$.items[0].receivedQty").value("0.000"));
        call(get(PENDING + "?q=cetiri"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(PENDING + "?orderId=" + second + "&orderId=" + betaOrder), owner)
                .andExpect(jsonPath("$.totalItems").value(2));
        call(get(PENDING + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_SEARCH_TOO_SHORT"));

        // Refusals take no number and save nothing.
        refused(owner, alpha, "PURCHASE_GRN_ORDER_NOT_OPEN", List.of(first, draft), line(amox, "B1", "1", "0"));
        refused(owner, alpha, "PURCHASE_GRN_ORDER_SUPPLIER_MISMATCH", List.of(first, betaOrder),
                line(amox, "B1", "1", "0"));
        refused(owner, alpha, "PURCHASE_GRN_ORDER_NO_MATCH", List.of(first), line(other, "P1", "1", "0"));
        call(post(GRN).contentType(JSON).content(receipt(alpha, List.of(UUID.randomUUID().toString()),
                line(amox, "B1", "1", "0"))), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_FOUND"));
        call(post(GRN).contentType(JSON).content(receipt(alpha, List.of(first, second, draft, betaOrder),
                line(amox, "B1", "1", "0"))), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_TOO_MANY_ORDERS"));

        // One note for both orders: 14 amoxicillin with 1 damaged = 13 counted (10 on the first, 3 on the second),
        // plus a medicine that was never ordered.
        String res = call(post(GRN).contentType(JSON).content(receipt(alpha, List.of(second, first),
                line(amox, "B1", "14", "1"), line(other, "P1", "2", "0"))), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(Matchers.endsWith("00001"))).andExpect(jsonPath("$.orders.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String note = JsonPath.read(res, "$.id");
        call(get(PENDING + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].pendingQty".formatted(first)).value("5.000"))
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].receivedQty".formatted(second)).value("3.000"))
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].pendingQty".formatted(second)).value("5.000"));
        call(get(GRN + "/" + note), owner).andExpect(jsonPath("$.orders.length()").value(2));
        // The order's own page says the same.
        call(get("/api/v1/purchase-orders/" + second), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].receivedQty").value("3.000"));

        // The rest of the first order arrives: it is complete and can't be received again.
        call(post(GRN).contentType(JSON).content(receipt(alpha, List.of(first), line(cetri, "C1", "5", "0"))), owner)
                .andExpect(status().isCreated());
        refused(owner, alpha, "PURCHASE_GRN_ORDER_NOTHING_PENDING", List.of(first), line(cetri, "C2", "1", "0"));

        // Another tenant sees none of it and can't receive against these orders.
        SignedUp intruder = CrossTenantSupport.signUp(mvc, "merge-other", "items-terms");
        Books theirs = books(intruder);
        series(intruder, theirs, "GRN");
        UUID theirSupplier = party(intruder, "SUPPLIER", "Gamma Agencies", true);
        UUID theirItem = item(intruder, "Amoxicillin 250", true);
        call(get(PENDING), intruder).andExpect(jsonPath("$.totalItems").value(0));
        call(get(PENDING + "?orderId=" + second), intruder).andExpect(jsonPath("$.totalItems").value(0));
        call(post(GRN).contentType(JSON).content(receipt(theirSupplier, List.of(second),
                line(theirItem, "B1", "1", "0"))), intruder).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_FOUND"));

        // Changing the note counts it against the same orders again: 9 instead of 13, all on the first order.
        call(put(GRN + "/" + note).header("If-Match", "\"0\"").contentType(JSON).content(receipt(alpha, List.of(),
                line(other, "P1", "2", "0"))), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_ORDER_NO_MATCH"));
        call(put(GRN + "/" + note).header("If-Match", "\"0\"").contentType(JSON).content(receipt(alpha, List.of(),
                line(amox, "B1", "9", "0"))), owner).andExpect(status().isOk());
        call(get(PENDING + "?supplierId=" + alpha), owner)
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].pendingQty".formatted(first)).value("1.000"))
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].pendingQty".formatted(second)).value("8.000"));

        // Cancelling the merged note makes its quantities pending again.
        call(post(GRN + "/" + note + "/cancel").header("If-Match", "\"1\"").contentType(JSON)
                .content("{\"reason\":\"Entered twice\"}"), owner).andExpect(status().isOk());
        call(get(PENDING + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].pendingQty".formatted(first)).value("10.000"))
                .andExpect(jsonPath("$.items[?(@.orderId == '%s')].pendingQty".formatted(second)).value("8.000"));

        // A role without order access can't read the list.
        mvc.perform(get(PENDING).header("Authorization", staff(owner, "BILLING_OPERATOR", books.branch())))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String orderLine(UUID item, String qty) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"rate\":\"10\"}".formatted(item, qty);
    }

    private String order(SignedUp who, UUID supplier, boolean issue, String... lines) throws Exception {
        String res = call(post(ORDERS).contentType(JSON).content("{\"supplierId\":\"%s\",\"lines\":[%s]}"
                .formatted(supplier, String.join(",", lines))), who).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.id");
        if (issue) {
            call(post(ORDERS + "/" + id + "/issue").header("If-Match", "\"0\""), who).andExpect(status().isOk());
        }
        return id;
    }

    private static String line(UUID item, String batch, String received, String damaged) {
        return ("{\"itemId\":\"%s\",\"batchNo\":\"%s\",\"expiryDate\":\"%s\",\"mrp\":\"20\",\"receivedQty\":\"%s\","
                + "\"damagedQty\":\"%s\"}").formatted(item, batch, LocalDate.now().plusYears(2), received, damaged);
    }

    private static String receipt(UUID supplier, List<String> orderIds, String... lines) {
        return "{\"supplierId\":\"%s\",\"purchaseOrderIds\":[%s],\"lines\":[%s]}".formatted(supplier,
                orderIds.stream().map(id -> "\"" + id + "\"").collect(java.util.stream.Collectors.joining(",")),
                String.join(",", lines));
    }

    private void refused(SignedUp who, UUID supplier, String code, List<String> orderIds, String line)
            throws Exception {
        call(post(GRN).contentType(JSON).content(receipt(supplier, orderIds, line)), who)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.field").value("purchaseOrderIds"));
    }

    private void series(SignedUp owner, Books books, String docType) throws Exception {
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
                        .formatted(books.branch(), docType, books.fy(), docType)), owner)
                .andExpect(status().isCreated());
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
