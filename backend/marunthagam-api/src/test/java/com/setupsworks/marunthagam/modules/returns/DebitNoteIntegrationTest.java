package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
 * Supplier debit notes (/purchase/debit-notes, RET-03) on PostgreSQL 17: list, filters, paging, detail, validation,
 * database constraints, permissions and another tenant's data. There is no create endpoint yet, so rows are inserted
 * with SQL under the tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class DebitNoteIntegrationTest {

    private static final String BASE = "/api/v1/purchase-debit-notes";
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
    void listFilterPageAndDetail() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dn-main", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "Alpha Distributors");
        UUID beta = party(owner, "Beta Pharma");
        UUID goods = purchaseReturn(owner, books, alpha, "PR/0001");
        LocalDate today = LocalDate.now();
        UUID posted = note(owner, books, "DN/0001", today.minusDays(3), alpha, goods, "POSTED", "112.0000");
        UUID draft = note(owner, books, "DN/0002", today.minusDays(1), beta, null, "DRAFT", "0");

        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].id").value(draft.toString()))
                .andExpect(jsonPath("$.items[0].returnDocNo").doesNotExist())
                .andExpect(jsonPath("$.items[1].docNo").value("DN/0001"))
                .andExpect(jsonPath("$.items[1].supplierName").value("Alpha Distributors"))
                .andExpect(jsonPath("$.items[1].returnDocNo").value("PR/0001"))
                .andExpect(jsonPath("$.items[1].grandTotal").value("112.0000"));
        call(get(BASE + "?status=posted"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()));
        call(get(BASE + "?supplierId=" + beta), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=dn/0001"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=BETA"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?from=" + today.minusDays(2)), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?to=" + today.minusDays(2)), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?size=1&page=1"), owner).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()));
        call(get(BASE + "?size=1&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0));

        call(get(BASE + "/" + posted), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.purchaseReturn.docNo").value("PR/0001"))
                .andExpect(jsonPath("$.purchaseReturn.reasonLabel").value("Expired"))
                .andExpect(jsonPath("$.grandTotal").value("112.0000"))
                .andExpect(jsonPath("$.postedAt").exists());
        call(get(BASE + "/" + draft), owner).andExpect(jsonPath("$.purchaseReturn").doesNotExist())
                .andExpect(jsonPath("$.postedAt").doesNotExist());
        call(get(BASE + "/options"), owner).andExpect(jsonPath("$.statuses.length()").value(3));
    }

    @Test
    void validationErrorsAreFriendlyProblems() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dn-valid", "items-terms");
        books(owner);
        call(get(BASE + "?status=DONE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_STATUS_INVALID"));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SEARCH_TOO_SHORT"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?q=%20%20&status="), owner).andExpect(status().isOk());
    }

    @Test
    void databaseRulesHoldWhenTheApplicationIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dn-db", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "Alpha Distributors");
        UUID beta = party(owner, "Beta Pharma");
        UUID goods = purchaseReturn(owner, books, alpha, "PR/0001");
        LocalDate today = LocalDate.now();
        note(owner, books, "DN/0001", today, alpha, goods, "DRAFT", "0");

        // a repeated number, an unknown status, a negative amount, and another supplier's return are all refused
        assertThatThrownBy(() -> note(owner, books, "DN/0001", today, alpha, null, "DRAFT", "0"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> note(owner, books, "DN/0002", today, alpha, null, "DONE", "0"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> note(owner, books, "DN/0003", today, alpha, null, "DRAFT", "-1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> note(owner, books, "DN/0004", today, beta, goods, "DRAFT", "0"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anotherTenantNeverSeesADebitNote() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "dn-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "dn-b", "items-terms");
        Books booksA = books(a);
        books(b);
        UUID supplierA = party(a, "Tenant A Supplier");
        UUID noteA = note(a, booksA, "DN/0001", LocalDate.now(), supplierA, null, "DRAFT", "0");

        call(get(BASE + "/" + noteA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_DEBIT_NOTE_NOT_FOUND"));
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?supplierId=" + supplierA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void onlyOwnerAndAccountantCanSee() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dn-perm", "items-terms");
        Books books = books(owner);
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        call(post(BASE).contentType(JSON).content("{}"), owner).andExpect(status().is4xxClientError());
        call(get(BASE), owner).andExpect(status().isOk());
        mvc.perform(get(BASE).header("Authorization", staff(owner, "ACCOUNTANT", books.branch())))
                .andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            String bearer = staff(owner, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + UUID.randomUUID()).header("Authorization", bearer))
                    .andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private UUID note(SignedUp who, Books books, String docNo, LocalDate date, UUID supplier, UUID goods,
            String status, String total) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                                                 return_id, status, taxable_total, grand_total, posted_at,
                                                 created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::numeric, ?::numeric, ?, now(), now())""",
                id, who.tenantId(), books.branch(), books.fy(), docNo, java.sql.Date.valueOf(date), supplier, goods,
                status, total, total, "POSTED".equals(status) ? Timestamp.from(Instant.now()) : null));
        return id;
    }

    private UUID purchaseReturn(SignedUp who, Books books, UUID supplier, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_return (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, reason,
                                             status, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date, ?, 'EXPIRED', 'DRAFT', now(), now())""",
                id, who.tenantId(), books.branch(), books.fy(), docNo, supplier));
        return id;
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
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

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
