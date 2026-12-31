package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Default transporter, transport mode and vehicle type of a supplier or customer (PTY-26) on PostgreSQL 17: the tenant
 * setting that switches the feature, option values from the platform lists, an inactive or another business's
 * transporter refused, If-Match, audit of the changed fields only, permissions and cross-tenant isolation.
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
class PartyTransportDefaultsIntegrationTest {

    private static final String MASTERS = "/api/v1/document-masters/transporters";

    @Test
    void defaultsAreOffUntilTheSettingIsOnThenSavedAndRead() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "trdefa", "items-terms");
        UUID supplier = party(a, "SUPPLIER", "Anand Pharma");
        String speed = transporter(a, "Speed Cargo");

        call(get(path(supplier)), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.transporterId").doesNotExist())
                .andExpect(jsonPath("$.transportModes[0].code").value("ROAD"))
                .andExpect(jsonPath("$.vehicleTypes[1].code").value("ODC")).andExpect(header("\"0\""));
        call(put(path(supplier)).header("If-Match", "\"0\""), a.bearer(), body(speed, "ROAD", "REGULAR"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_TRANSPORT_DEFAULTS_OFF"));

        switchOn(a);
        call(put(path(supplier)).header("If-Match", "\"0\""), a.bearer(), body(speed, "ROAD", "ODC"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.transporterName").value("Speed Cargo"))
                .andExpect(jsonPath("$.transporterActive").value(true))
                .andExpect(jsonPath("$.transportModeLabel").value("Road"))
                .andExpect(jsonPath("$.vehicleTypeLabel").value("Over dimensional cargo"))
                .andExpect(jsonPath("$.version").value(1)).andExpect(header("\"1\""));
        call(get(path(supplier)), a.bearer(), null).andExpect(jsonPath("$.transportMode").value("ROAD"));

        // A stale version is a conflict; the whole set is replaced, so nothing sent clears everything.
        call(put(path(supplier)).header("If-Match", "\"0\""), a.bearer(), "{}").andExpect(status().isConflict());
        call(put(path(supplier)).header("If-Match", "\"1\""), a.bearer(), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.transporterId").doesNotExist()).andExpect(jsonPath("$.transportMode").doesNotExist());
        call(put(path(supplier)), a.bearer(), "{}").andExpect(status().isPreconditionRequired());
    }

    @Test
    void optionsAndTransportersAreChecked() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "trvala", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "trvalb", "items-terms");
        switchOn(a);
        UUID customer = party(a, "CUSTOMER", "Ravi Stores");
        String mine = transporter(a, "Mine Logistics");
        String theirs = transporter(b, "Theirs Logistics");

        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), body(mine, "BOAT", null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_TRANSPORT_MODE_INVALID"));
        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), body(mine, "ROAD", "HUGE"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_VEHICLE_TYPE_INVALID"));
        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), body(mine, "road", null))
                .andExpect(status().isBadRequest());
        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), "{\"transporterId\":\"nope\"}")
                .andExpect(status().isBadRequest());
        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), body(theirs, null, null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_TRANSPORTER_INVALID"));
        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), body(UUID.randomUUID().toString(), null, null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_TRANSPORTER_INVALID"));

        // Inactive: refused as a new default; an existing default stays, is flagged, and its other values can change.
        call(put(path(customer)).header("If-Match", "\"0\""), a.bearer(), body(mine, "AIR", null)).andExpect(status().isOk());
        deactivate(a, mine);
        call(get(path(customer)), a.bearer(), null).andExpect(jsonPath("$.transporterName").value("Mine Logistics"))
                .andExpect(jsonPath("$.transporterActive").value(false));
        call(put(path(customer)).header("If-Match", "\"1\""), a.bearer(), body(mine, "RAIL", null)).andExpect(status().isOk());
        UUID other = party(a, "SUPPLIER", "Other Supplier");
        call(put(path(other)).header("If-Match", "\"0\""), a.bearer(), body(mine, null, null))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_TRANSPORTER_INVALID"));

        // The database refuses a foreign transporter and an unknown option even around the service.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update("update party set transporter_id = ?::uuid where id = ?", theirs, customer)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update("update party set vehicle_type = 'HUGE' where id = ?", customer)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void auditHoldsOnlyTheChangedFields() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "trauda", "items-terms");
        switchOn(a);
        UUID supplier = party(a, "SUPPLIER", "Audit Supplier");
        String t = transporter(a, "Audit Cargo");
        call(put(path(supplier)).header("If-Match", "\"0\""), a.bearer(), body(t, "ROAD", "REGULAR")).andExpect(status().isOk());
        call(put(path(supplier)).header("If-Match", "\"1\""), a.bearer(), body(t, "RAIL", "REGULAR")).andExpect(status().isOk());
        // No change at all: still a save (the version moves) but nothing to audit.
        call(put(path(supplier)).header("If-Match", "\"2\""), a.bearer(), body(t, "RAIL", "REGULAR")).andExpect(status().isOk());

        List<Map<String, Object>> rows = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForList("""
                select before::text as before, after::text as after from audit_log
                 where entity_type = 'SUPPLIER' and entity_id = ? and summary = 'Changed the default transport' order by at""",
                supplier.toString()));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("after").toString()).contains("defaultTransporter", "Audit Cargo", "ROAD", "REGULAR");
        assertThat(rows.get(1).get("before").toString()).contains("ROAD").doesNotContain("defaultTransporter")
                .doesNotContain("defaultVehicleType");
        assertThat(rows.get(1).get("after").toString()).contains("RAIL").doesNotContain("Audit Cargo");
    }

    @Test
    void permissionsAndAnotherBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "trpera", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "trperb", "items-terms");
        switchOn(a);
        UUID supplier = party(a, "SUPPLIER", "Perm Supplier");
        UUID customer = party(a, "CUSTOMER", "Perm Customer");
        UUID doctor = party(a, "DOCTOR", "Dr Perm");
        String t = transporter(a, "Perm Cargo");

        // Anonymous: 401. Another business: 404 for read and write, even with its own valid transporter.
        mvc.perform(get(path(supplier))).andExpect(status().isUnauthorized());
        mvc.perform(put(path(supplier)).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        call(get(path(supplier)), b.bearer(), null).andExpect(status().isNotFound());
        call(put(path(supplier)).header("If-Match", "\"0\""), b.bearer(), body(transporter(b, "B Cargo"), null, null))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_NOT_FOUND"));
        call(get(path(doctor)), a.bearer(), null).andExpect(status().isNotFound());
        call(get(path(UUID.randomUUID())), a.bearer(), null).andExpect(status().isNotFound());

        // A billing operator sees a customer's defaults (customer view) but not a supplier's, and changes neither.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        call(get(path(customer)), billing, null).andExpect(status().isOk());
        call(get(path(supplier)), billing, null).andExpect(status().isForbidden());
        call(put(path(customer)).header("If-Match", "\"0\""), billing, body(t, "ROAD", null)).andExpect(status().isForbidden());
        // An inventory manager may change them.
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        call(put(path(supplier)).header("If-Match", "\"0\""), inventory, body(t, "ROAD", null)).andExpect(status().isOk());
    }

    private static String path(UUID party) {
        return "/api/v1/parties/" + party + "/transport-defaults";
    }

    private static String body(String transporterId, String mode, String vehicle) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"transporterId\":").append(transporterId == null ? "null" : "\"" + transporterId + "\"");
        sb.append(",\"transportMode\":").append(mode == null ? "null" : "\"" + mode + "\"");
        sb.append(",\"vehicleType\":").append(vehicle == null ? "null" : "\"" + vehicle + "\"");
        return sb.append("}").toString();
    }

    private static org.springframework.test.web.servlet.ResultMatcher header(String etag) {
        return org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("ETag", etag);
    }

    private void switchOn(SignedUp who) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'party.transport_defaults', 'true', now())
                on conflict (tenant_id, key) do update set value = 'true'""", who.tenantId()));
    }

    private String transporter(SignedUp who, String name) throws Exception {
        String res = call(post(MASTERS), who.bearer(), "{\"name\":\"" + name + "\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private void deactivate(SignedUp who, String id) throws Exception {
        String name = TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject("select name from transporter where id = ?::uuid", String.class, id));
        call(put(MASTERS + "/" + id).header("If-Match", "\"0\""), who.bearer(),
                "{\"name\":\"" + name + "\",\"active\":false}").andExpect(status().isOk());
    }

    private UUID party(SignedUp who, String type, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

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
}
