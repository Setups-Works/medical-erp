package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Custom fields (PLT-30) on PostgreSQL 17: definitions, typed values, required, searchable and printable fields, posted documents. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sp-terms"
})
@AutoConfigureMockMvc
class CustomFieldIntegrationTest {

    private static final String URL = "/api/v1/custom-fields";
    private static final String PASS = "tenant-pass-123";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private ResultActions login(String email, String device) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).header("User-Agent", device).with(r -> {
            r.setRemoteAddr("10.4.4.4");
            return r;
        }).content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, PASS)));
    }

    private String staff(SignedUp owner, String role) {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode(PASS), "Staff " + role, Set.of(role), Instant.now())));
        return email;
    }

    private String bearer(String email) throws Exception {
        return "Bearer " + JsonPath.read(login(email, "StaffBrowser/1.0").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String def(UUID id, String target, String key, String label, String type, String options, boolean required, boolean searchable, boolean printable) {
        return "{\"id\":\"%s\",\"target\":\"%s\",\"key\":\"%s\",\"label\":\"%s\",\"type\":\"%s\",\"options\":%s,\"required\":%s,\"searchable\":%s,\"printable\":%s}".formatted(id, target, key, label, type, options, required, searchable, printable);
    }

    private static String vals(String target, UUID record, String... pairs) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            b.append(i == 0 ? "" : ",").append('"').append(pairs[i]).append("\":").append(pairs[i + 1] == null ? "null" : "\"" + pairs[i + 1] + "\"");
        }
        return "{\"target\":\"%s\",\"recordId\":\"%s\",\"values\":{%s}}".formatted(target, record, b);
    }

    private UUID party(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', ?, true, ?, ?)", id, owner.tenantId(), name, now, now));
        return id;
    }

    @Test
    void fieldsAreDefinedPerBusinessAndValuesAreCheckedByType() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cf1", "sp-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "cf2", "sp-terms");
        String b = owner.bearer();
        call(get(URL + "/options"), b).andExpect(status().isOk()).andExpect(jsonPath("$.targets.length()").value(6)).andExpect(jsonPath("$.types.length()").value(4));

        UUID license = Uuids.v7();
        UUID tier = Uuids.v7();
        UUID since = Uuids.v7();
        UUID limit = Uuids.v7();
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(license, "PARTY", "licence_no", "Licence number", "TEXT", "null", true, true, true)), b).andExpect(status().isCreated()).andExpect(jsonPath("$.targetLabel").value("Customers and suppliers")).andExpect(jsonPath("$.version").value(0));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(license, "PARTY", "licence_no", "Licence number", "TEXT", "null", true, true, true)), b).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(license.toString()));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(tier, "PARTY", "tier", "Tier", "LIST", "[\"Gold\",\"Silver\"]", false, true, false)), b).andExpect(status().isCreated()).andExpect(jsonPath("$.options.length()").value(2));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(since, "PARTY", "member_since", "Member since", "DATE", "null", false, true, true)), b).andExpect(status().isCreated());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(limit, "PARTY", "visit_limit", "Visit limit", "NUMBER", "null", false, true, false)), b).andExpect(status().isCreated());
        // Rules on a definition.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "licence_no", "Another", "TEXT", "null", false, false, false)), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CUSTOM_FIELD_KEY_TAKEN"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "other_key", "LICENCE NUMBER", "TEXT", "null", false, false, false)), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CUSTOM_FIELD_LABEL_TAKEN"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "Bad Key", "X", "TEXT", "null", false, false, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("key"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "NOPE", "k1", "X", "TEXT", "null", false, false, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("target"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "k2", "X", "COLOUR", "null", false, false, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("type"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "k3", "X", "LIST", "[\"Only one\"]", false, false, false)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("options"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "k4", "X", "LIST", "[\"A\",\"a\"]", false, false, false)), b).andExpect(status().isBadRequest());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "k5", "X", "TEXT", "[\"A\",\"B\"]", false, false, false)), b).andExpect(status().isBadRequest());
        call(get(URL + "?target=PARTY&active=true"), b).andExpect(jsonPath("$.length()").value(4));

        // Values: a required field must be filled, each type is checked.
        UUID customer = party(owner, "Ravi Medicals");
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, tier.toString(), "Gold")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("licence_no"));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, license.toString(), "TN-123", tier.toString(), "Bronze")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("tier"));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, license.toString(), "TN-123", limit.toString(), "12.34567")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("visit_limit"));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, license.toString(), "TN-123", since.toString(), "31/12/2026")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("member_since"));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, license.toString(), "TN-123", tier.toString(), "Gold", limit.toString(), "12.50", since.toString(), "2026-01-15")), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.length()").value(4)).andExpect(jsonPath("$.fields[?(@.key=='visit_limit')].value").value(org.hamcrest.Matchers.contains("12.5"))).andExpect(jsonPath("$.fields[?(@.key=='member_since')].value").value(org.hamcrest.Matchers.contains("2026-01-15")));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, license.toString(), null)), b).andExpect(status().isBadRequest());
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, tier.toString(), "")), b).andExpect(status().isOk()).andExpect(jsonPath("$.fields[?(@.key=='tier')].value").value(org.hamcrest.Matchers.contains((Object) null)));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", Uuids.v7(), license.toString(), "x")), b).andExpect(status().isNotFound());
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, UUID.randomUUID().toString(), "x")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("values"));

        // Search and print.
        call(get(URL + "/search?fieldId=" + license + "&q=tn-1"), b).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].recordId").value(customer.toString()));
        call(get(URL + "/search?fieldId=" + limit + "&q=12.5"), b).andExpect(jsonPath("$.length()").value(1));
        call(get(URL + "/search?fieldId=" + since + "&q=2026-01-15"), b).andExpect(jsonPath("$.length()").value(1));
        call(get(URL + "/search?fieldId=" + license + "&q=nothing"), b).andExpect(jsonPath("$.length()").value(0));
        call(get(URL + "/search?fieldId=" + license + "&q="), b).andExpect(status().isBadRequest());
        call(get(URL + "/values?target=PARTY&recordId=" + customer + "&printableOnly=true"), b).andExpect(jsonPath("$.fields.length()").value(2)).andExpect(jsonPath("$.fields[?(@.key=='licence_no')].value").value(org.hamcrest.Matchers.contains("TN-123")));

        // Change: key, target and type stay; a used choice can't go; switching off hides the field but keeps its values.
        String d = call(get(URL + "?target=PARTY"), b).andReturn().getResponse().getContentAsString();
        long ver = ((Number) JsonPath.<List<Number>>read(d, "$[?(@.key=='tier')].version").get(0)).longValue();
        call(put(URL + "/" + tier).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Tier\",\"options\":[\"Gold\",\"Silver\",\"Bronze\"],\"required\":false,\"searchable\":true,\"printable\":false,\"active\":true}"), b).andExpect(status().isBadRequest());
        call(put(URL + "/" + tier).header("If-Match", "\"" + ver + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Tier\",\"options\":[\"Gold\",\"Silver\",\"Bronze\"],\"required\":false,\"searchable\":true,\"printable\":true,\"active\":true}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.options.length()").value(3)).andExpect(jsonPath("$.version").value(ver + 1)).andExpect(jsonPath("$.type").value("LIST"));
        call(put(URL + "/" + tier).header("If-Match", "\"" + ver + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Tier\",\"options\":[\"Gold\",\"Silver\"],\"required\":false,\"searchable\":true,\"printable\":true,\"active\":true}"), b).andExpect(status().isConflict());
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, tier.toString(), "Silver")), b).andExpect(status().isOk());
        call(put(URL + "/" + tier).header("If-Match", "\"" + (ver + 1) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Tier\",\"options\":[\"Gold\",\"Bronze\"],\"required\":false,\"searchable\":true,\"printable\":true,\"active\":true}"), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CUSTOM_FIELD_CHOICE_IN_USE"));
        call(put(URL + "/" + tier).header("If-Match", "\"" + (ver + 1) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Tier\",\"options\":[\"Gold\",\"Silver\",\"Bronze\"],\"required\":false,\"searchable\":true,\"printable\":true,\"active\":false}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(URL + "/values?target=PARTY&recordId=" + customer), b).andExpect(jsonPath("$.fields.length()").value(3));
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from custom_field_value where field_id = ?", Long.class, tier))).isEqualTo(1L);

        // Another business has none of this.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.length()").value(0));
        call(get(URL + "/values?target=PARTY&recordId=" + customer), other.bearer()).andExpect(status().isNotFound());
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", customer, license.toString(), "x")), other.bearer()).andExpect(status().isNotFound());
        call(get(URL + "/search?fieldId=" + license + "&q=tn"), other.bearer()).andExpect(status().isNotFound());
        call(put(URL + "/" + tier).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Hacked\",\"required\":false,\"searchable\":false,\"printable\":false,\"active\":true}"), other.bearer()).andExpect(status().isNotFound());
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type in ('CUSTOM_FIELD','CUSTOM_FIELD_VALUE')", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(6L);
    }

    @Test
    void aPostedDocumentKeepsItsValues() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cf3", "sp-terms");
        String b = owner.bearer();
        UUID f = Uuids.v7();
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(f, "SALES_INVOICE", "po_ref", "PO reference", "TEXT", "null", false, true, true)), b).andExpect(status().isCreated());
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID invoice = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Doc Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', ?, ?)", company, owner.tenantId(), now, now);
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', ?, ?)", branch, owner.tenantId(), company, now, now);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', ?, ?)", fy, owner.tenantId(), company, now, now);
            jdbc.update("insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, created_at, updated_at) values (?, ?, ?, ?, ?, 'DRAFT-1', current_date, ?, ?)", invoice, owner.tenantId(), branch, company, fy, now, now);
            return null;
        });
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("SALES_INVOICE", invoice, f.toString(), "PO-77")), b).andExpect(status().isOk()).andExpect(jsonPath("$.locked").value(false));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update sales_invoice set status = 'POSTED', posted_at = now() where id = ?", invoice));
        call(get(URL + "/values?target=SALES_INVOICE&recordId=" + invoice), b).andExpect(jsonPath("$.locked").value(true)).andExpect(jsonPath("$.fields[0].value").value("PO-77"));
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("SALES_INVOICE", invoice, f.toString(), "PO-88")), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CUSTOM_FIELD_LOCKED"));
        call(get(URL + "/values?target=SALES_INVOICE&recordId=" + invoice + "&printableOnly=true"), b).andExpect(jsonPath("$.fields[0].value").value("PO-77"));
    }

    @Test
    void permissionsFollowTheCustomFieldPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "cf4", "sp-terms");
        String cashier = bearer(staff(owner, "CASHIER"));
        String admin = bearer(staff(owner, "ADMIN"));
        String pharmacist = bearer(staff(owner, "PHARMACIST"));
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL), cashier).andExpect(status().isOk());
        call(get(URL + "/options"), pharmacist).andExpect(status().isOk());
        for (String t : new String[] { cashier, admin, pharmacist }) {
            call(post(URL).contentType(MediaType.APPLICATION_JSON).content(def(Uuids.v7(), "PARTY", "k1", "X", "TEXT", "null", false, false, false)), t).andExpect(status().isForbidden());
            call(put(URL + "/" + Uuids.v7()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"X\",\"required\":false,\"searchable\":false,\"printable\":false,\"active\":true}"), t).andExpect(status().isForbidden());
        }
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", Uuids.v7())), cashier).andExpect(status().isForbidden());
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", Uuids.v7())), pharmacist).andExpect(status().isForbidden());
        call(put(URL + "/values").contentType(MediaType.APPLICATION_JSON).content(vals("PARTY", Uuids.v7())), admin).andExpect(status().isNotFound());
    }
}
