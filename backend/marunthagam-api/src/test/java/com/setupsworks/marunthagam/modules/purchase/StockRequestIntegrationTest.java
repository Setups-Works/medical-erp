package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Notify when available (CRM-11): recording, the short book, the arrival check with its message channels, collecting, cancelling, branch and permission rules, cross-tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class StockRequestIntegrationTest {

    private static final String BASE = "/api/v1/stock-requests";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @MockitoBean
    TenantSms sms;
    @MockitoBean
    WhatsAppSender whatsapp;

    @Test
    void aRequestFeedsTheShortBookAndTheCustomerIsToldWhenStockArrives() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "stockreq", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "stockreqb", "items-terms");
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID item = Uuids.v7();
        UUID stocked = Uuids.v7();
        UUID batch = Uuids.v7();
        UUID customer = Uuids.v7();
        UUID other = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, a.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, a.tenantId(), company);
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Rare tablet', true, now(), now())", item, a.tenantId());
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Common tablet', true, now(), now())", stocked, a.tenantId());
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'C1', current_date + 400, 20, 8, 'ACTIVE', now(), now())", batch, a.tenantId(), branch, stocked);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 20, now(), now())", batch, a.tenantId(), branch);
            jdbc.update("insert into party (id, tenant_id, party_type, name, phone, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Asha Customer', '9876543210', true, now(), now())", customer, a.tenantId());
            jdbc.update("insert into party (id, tenant_id, party_type, name, phone, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Ravi Customer', '9123456780', true, now(), now())", other, a.tenantId());
            return null;
        });

        read(a, "/options").andExpect(status().isOk()).andExpect(jsonPath("$.branches.length()").value(1)).andExpect(jsonPath("$.branches[0].name").value("Main shop"));
        // Rules: every field, the stocked medicine is refused, then the real request.
        String id1 = UUID.randomUUID().toString();
        send(a, body(id1, branch, customer, UUID.randomUUID(), "2")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_ITEM_INVALID"));
        send(a, body(id1, branch, UUID.randomUUID(), item, "2")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_CUSTOMER_INVALID"));
        send(a, body(id1, branch, customer, item, "0")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_QTY_INVALID"));
        send(a, body(id1, UUID.randomUUID(), customer, item, "2")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_BRANCH_INVALID"));
        send(a, body(id1, branch, customer, stocked, "2")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_IN_STOCK"));
        assertThat(count(a, "select count(*) from stock_request")).isZero();

        send(a, body(id1, branch, customer, item, "3")).andExpect(status().isCreated()).andExpect(jsonPath("$.replayed").value(false)).andExpect(jsonPath("$.request.status").value("OPEN")).andExpect(jsonPath("$.request.qty").value("3"))
                .andExpect(jsonPath("$.request.shortBookFed").value(true)).andExpect(jsonPath("$.request.customerName").value("Asha Customer")).andExpect(jsonPath("$.request.itemName").value("Rare tablet"));
        assertThat(count(a, "select count(*) from short_book_entry where status = 'OPEN' and item_id = '" + item + "'")).isEqualTo(1);
        send(a, body(id1, branch, customer, item, "3")).andExpect(status().isOk()).andExpect(jsonPath("$.replayed").value(true));
        send(a, body(UUID.randomUUID().toString(), branch, customer, item, "1")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_DUPLICATE"));
        // A second customer for the same medicine: another request, the short book keeps its one open entry.
        String id2 = UUID.randomUUID().toString();
        send(a, body(id2, branch, other, item, "1")).andExpect(status().isCreated()).andExpect(jsonPath("$.request.shortBookFed").value(false));
        assertThat(count(a, "select count(*) from short_book_entry where status = 'OPEN' and item_id = '" + item + "'")).isEqualTo(1);

        // No stock yet: nothing to tell. Stock arrives (2, then 10): the first request needs 3, the second needs 1.
        call(post(BASE + "/check"), a).andExpect(status().isOk()).andExpect(jsonPath("$.notified").value(0));
        verify(sms, never()).send(any(), any(), any());
        UUID rareBatch = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'R1', current_date + 400, 20, 8, 'ACTIVE', now(), now())", rareBatch, a.tenantId(), branch, item);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 2, now(), now())", rareBatch, a.tenantId(), branch);
            return null;
        });
        // SMS is switched on, WhatsApp is not: the customer who needs 1 is told by SMS, the one who needs 3 keeps waiting.
        when(sms.ready("STOCK_AVAILABLE")).thenReturn(true);
        when(sms.send(any(), any(), any())).thenReturn(new TenantSms.Result("SENT", null));
        when(whatsapp.enabled()).thenReturn(false);
        call(post(BASE + "/check"), a).andExpect(jsonPath("$.notified").value(1)).andExpect(jsonPath("$.sent").value(1));
        verify(sms, times(1)).send(any(), any(), any());
        read(a, "").andExpect(jsonPath("$.items[0].status").value("NOTIFIED")).andExpect(jsonPath("$.items[0].customerName").value("Ravi Customer")).andExpect(jsonPath("$.items[0].notifyChannel").value("SMS")).andExpect(jsonPath("$.items[0].notifyStatus").value("SENT"))
                .andExpect(jsonPath("$.open").value(1)).andExpect(jsonPath("$.notified").value(1));
        // A second check does not message again.
        call(post(BASE + "/check"), a).andExpect(jsonPath("$.notified").value(0));
        verify(sms, times(1)).send(any(), any(), any());

        // More stock: the other request is claimed, but the SMS provider fails: recorded as FAILED, never retried.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("update stock_balance set qty = 10 where batch_id = ?", rareBatch));
        when(sms.send(any(), any(), any())).thenReturn(new TenantSms.Result("FAILED", "provider down"));
        call(post(BASE + "/check"), a).andExpect(jsonPath("$.notified").value(1)).andExpect(jsonPath("$.notSent").value(1));
        read(a, "?status=NOTIFIED&q=asha").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].notifyStatus").value("FAILED"));
        read(a, "?status=BOGUS").andExpect(status().isBadRequest());

        // Collecting and cancelling need the current version, a reason to cancel, and can't repeat.
        String list = read(a, "").andReturn().getResponse().getContentAsString();
        String idAsha = JsonPath.<java.util.List<String>>read(list, "$.items[?(@.customerName == 'Asha Customer')].id").getFirst();
        String idRavi = JsonPath.<java.util.List<String>>read(list, "$.items[?(@.customerName == 'Ravi Customer')].id").getFirst();
        act(a, idAsha, "fulfil", 9, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        act(a, idAsha, "fulfil", 1, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FULFILLED"));
        act(a, idAsha, "fulfil", 2, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_CLOSED"));
        act(a, idRavi, "cancel", 1, "{\"reason\":\"x\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STOCK_REQUEST_REASON_INVALID"));
        act(a, idRavi, "cancel", 1, "{\"reason\":\"Customer bought elsewhere\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.closeReason").value("Customer bought elsewhere"));
        // A cancelled request frees the customer to ask again (stock is now there, so that is refused as in stock).
        assertThat(count(a, "select count(*) from audit_log where entity_type = 'STOCK_REQUEST'")).isEqualTo(6);

        // Permissions: an inventory manager has no stock-request permission; a pharmacist at no branch sees nothing and can't record.
        String im = staff(a, "INVENTORY_MANAGER", branch);
        mvc.perform(get(BASE).header("Authorization", im)).andExpect(status().isForbidden());
        String ph = staff(a, "PHARMACIST", null);
        mvc.perform(get(BASE).header("Authorization", ph)).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post(BASE).header("Authorization", ph).contentType(MediaType.APPLICATION_JSON).content(body(UUID.randomUUID().toString(), branch, customer, item, "1"))).andExpect(status().isBadRequest());

        // Another tenant sees nothing and can touch nothing.
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        act(b, idRavi, "cancel", 2, "{\"reason\":\"Not mine\"}").andExpect(status().isNotFound());
        act(b, idAsha, "fulfil", 2, null).andExpect(status().isNotFound());
        send(b, body(UUID.randomUUID().toString(), branch, customer, item, "1")).andExpect(status().isBadRequest());
    }

    private String body(String id, UUID branch, UUID customer, UUID item, String qty) {
        return "{\"id\":\"%s\",\"branchId\":\"%s\",\"customerId\":\"%s\",\"itemId\":\"%s\",\"qty\":\"%s\"}".formatted(id, branch, customer, item, qty);
    }

    private ResultActions send(SignedUp who, String json) throws Exception {
        return mvc.perform(post(BASE).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions read(SignedUp who, String suffix) throws Exception {
        return mvc.perform(get(BASE + suffix).header("Authorization", who.bearer()));
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions act(SignedUp who, String id, String what, long version, String json) throws Exception {
        var req = post(BASE + "/" + id + "/" + what).header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"");
        return mvc.perform(json == null ? req : req.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private String staff(SignedUp owner, String role, UUID branch) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        if (branch != null) {
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())", user.getId(), owner.tenantId(), branch));
        }
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
