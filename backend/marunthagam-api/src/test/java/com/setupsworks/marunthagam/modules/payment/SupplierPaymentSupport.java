package com.setupsworks.marunthagam.modules.payment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/** Direct-SQL fixtures for the supplier payment tests: books, parties, bills, modes, number series. Synthetic data only. */
final class SupplierPaymentSupport {

    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    record Books(UUID company, UUID branch, UUID fy) {
    }

    private final JdbcTemplate jdbc;

    SupplierPaymentSupport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Books books(SignedUp who, boolean withSeries) {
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
                    values (?, ?, ?, ?, ?, ?, now(), now())""", books.fy(), who.tenantId(), books.company(),
                    TODAY.minusDays(200), TODAY.plusDays(160), TODAY.minusDays(200));
            if (withSeries) {
                series(who, books.branch(), books.fy());
            }
            return null;
        });
        return books;
    }

    void series(SignedUp who, UUID branch, UUID fy) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at,
                                           updated_at)
                values (?, ?, ?, 'PAY', ?, 'PAY', 6, now(), now())""", Uuids.v7(), who.tenantId(), branch, fy));
    }

    UUID branch(SignedUp who, Books books, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                    city, state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), books.company(), name, code));
        return id;
    }

    UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    void mode(SignedUp who, String code, String name, boolean active) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into payment_mode (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), code, name, active));
    }

    /** A header-only invoice: the payment reads the grand total. Returns its id. */
    UUID invoice(SignedUp who, Books books, UUID branch, UUID supplier, String docNo, String date, String status,
            String grand) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, status, taxable_total, grand_total, posted_at,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric, ?, now(), now())""",
                id, who.tenantId(), branch, books.fy(), docNo, date, supplier, "S-" + docNo, date, status,
                grand, grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now())));
        return id;
    }

    void debitNote(SignedUp who, Books books, UUID branch, UUID supplier, String docNo, String date, String grand) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, status,
                    taxable_total, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, 'POSTED', ?::numeric, ?::numeric, now(), now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date, supplier, grand, grand));
    }

    static String bearerFor(MockMvc mvc, AppUserRepository users, PasswordEncoder encoder, SignedUp owner, String role)
            throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                encoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
