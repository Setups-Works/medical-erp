package com.setupsworks.marunthagam.modules.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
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

/**
 * Synthetic stock for the Low stock, Valuation and Reconciliation integration tests: branches, medicines, batches,
 * balances and ledger movements inserted with SQL as the tenant (nothing posts stock except adjustments yet), plus
 * staff of a given role. Never real data.
 */
final class LedgerFixture {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final LocalDate TODAY = LocalDate.now(IST);

    record Branches(UUID main, UUID second) {
    }

    private final MockMvc mvc;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;

    LedgerFixture(MockMvc mvc, JdbcTemplate jdbc, AppUserRepository users, PasswordEncoder passwordEncoder) {
        this.mvc = mvc;
        this.jdbc = jdbc;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    /** A moment on a pharmacy day (India time). */
    static Instant at(LocalDate day, int hour, int minute, int second) {
        return day.atTime(hour, minute, second).atZone(IST).toInstant();
    }

    Branches branches(SignedUp who) {
        UUID company = Uuids.v7();
        Branches br = new Branches(Uuids.v7(), Uuids.v7());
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
                    br.main(), who.tenantId(), company);
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    br.second(), who.tenantId(), company);
            return null;
        });
        return br;
    }

    UUID item(SignedUp who, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    /** A batch expiring in a year; {@code landed} / {@code purchase} are decimal text or null. */
    UUID batch(SignedUp who, UUID branch, UUID item, String batchNo, String landed, String purchase) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost,
                                   purchase_rate, status, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 20, ?::numeric, ?::numeric, 'ACTIVE', now(), now())""", id, who.tenantId(),
                branch, item, batchNo, TODAY.plusDays(365), landed, purchase));
        return id;
    }

    /** The cached balance row (a batch may have none, or one that no longer matches its ledger: that is drift). */
    void balance(SignedUp who, UUID branch, UUID batch, String qty) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                values (?, ?, ?, ?::numeric, now(), now())
                on conflict (batch_id) do update set qty = excluded.qty""", batch, who.tenantId(), branch, qty));
    }

    void movement(SignedUp who, UUID branch, UUID batch, String qtyChange, Instant occurredAt) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                                                occurred_at, created_at)
                values (?, ?, ?, ?, ?::numeric, 'OPENING', ?, now())""", Uuids.v7(), who.tenantId(), branch, batch,
                qtyChange, OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC)));
    }

    /** A movement of a given type, optionally pointing at a source document (both source values or neither). */
    void movement(SignedUp who, UUID branch, UUID batch, String qtyChange, Instant occurredAt, String type,
            String sourceType, UUID sourceId) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                                                occurred_at, source_type, source_id, created_at)
                values (?, ?, ?, ?, ?::numeric, ?, ?, ?, ?, now())""", Uuids.v7(), who.tenantId(), branch, batch,
                qtyChange, type, OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC), sourceType, sourceId));
    }

    /** An approved stock adjustment document (only its number matters to the movement history). */
    UUID adjustment(SignedUp who, UUID branch, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, branch);
            UUID fy = Uuids.v7();
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", fy, who.tenantId(), company, TODAY.minusDays(100),
                    TODAY.plusDays(200), TODAY.minusDays(100));
            jdbc.update("""
                    insert into stock_adjustment (id, tenant_id, branch_id, fy_id, doc_no, status, reason_code, note,
                                                  decided_by, decided_at, created_at, created_by, updated_at)
                    values (?, ?, ?, ?, ?, 'APPROVED', 'CORRECTION', 'Synthetic adjustment', ?, now(), now(), ?, now())""",
                    id, who.tenantId(), branch, fy, docNo, Uuids.v7(), who.userId());
            return null;
        });
        return id;
    }

    /** A batch whose balance and ledger agree: one OPENING movement and a matching balance. */
    UUID stocked(SignedUp who, UUID branch, UUID item, String batchNo, String qty, String landed) {
        UUID id = batch(who, branch, item, batchNo, landed, null);
        movement(who, branch, id, qty, Instant.now());
        balance(who, branch, id, qty);
        return id;
    }

    String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
