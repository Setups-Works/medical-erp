package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The prescription gate (POS-06): which medicines need a prescription, what satisfies it, and who may ask. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=gate-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class PrescriptionGateIntegrationTest {

    private static final String GATE = "/api/v1/compliance/prescription-gate/check";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String PASSWORD = "staff-pass-12345";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired PrescriptionGate gate;

    @Test
    void onlyConfirmedMedicinesNeedAPrescriptionAndUnconfirmedOnesWarn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "gate-needs", "gate-terms");
        UUID branch = branch(owner);
        UUID byFlag = item(owner, "Test Flag Tablet", null, true);
        UUID bySchedule = item(owner, "Test Schedule Tablet", "H", null);
        UUID unconfirmed = item(owner, "Test Unknown Tablet", "H1", null);
        UUID otc = item(owner, "Test Plain Syrup", "OTC", null);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into schedule_rule (tenant_id, schedule_code, rx_required, created_at, updated_at)
                values (?, 'H', true, now(), now())""", owner.tenantId()));

        // A plain bill needs nothing.
        gate(owner, branch, List.of(otc), null).andExpect(status().isOk()).andExpect(jsonPath("$.required").value(false))
                .andExpect(jsonPath("$.satisfied").value(true)).andExpect(jsonPath("$.problemCode").doesNotExist());
        // Unconfirmed never blocks, but is named.
        gate(owner, branch, List.of(unconfirmed), null).andExpect(jsonPath("$.required").value(false))
                .andExpect(jsonPath("$.satisfied").value(true)).andExpect(jsonPath("$.unconfirmed.length()").value(1))
                .andExpect(jsonPath("$.unconfirmed[0].itemName").value("Test Unknown Tablet"));
        // Flag or schedule rule: needed, and missing.
        gate(owner, branch, List.of(byFlag, bySchedule, otc), null).andExpect(jsonPath("$.required").value(true))
                .andExpect(jsonPath("$.satisfied").value(false))
                .andExpect(jsonPath("$.problemCode").value("COMPLIANCE_PRESCRIPTION_REQUIRED"))
                .andExpect(jsonPath("$.requirements.length()").value(2));
        // The same item twice counts once.
        gate(owner, branch, List.of(byFlag, byFlag), null).andExpect(jsonPath("$.requirements.length()").value(1));
    }

    @Test
    void thePrescriptionMustExistBelongToTheBranchAndNotBeLinkedElsewhere() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "gate-rx", "gate-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "gate-rx-other", "gate-terms");
        UUID branch = branch(owner);
        UUID second = secondBranch(owner);
        UUID needs = item(owner, "Test Flag Tablet", null, true);
        UUID rx = capture(owner, branch);
        UUID foreign = capture(other, branch(other));

        gate(owner, branch, List.of(needs), rx).andExpect(jsonPath("$.satisfied").value(true));
        gate(owner, branch, List.of(needs), Uuids.v7()).andExpect(jsonPath("$.problemCode").value("COMPLIANCE_PRESCRIPTION_NOT_FOUND"));
        // Another business's prescription is exactly as invisible as a missing one.
        gate(owner, branch, List.of(needs), foreign).andExpect(jsonPath("$.problemCode").value("COMPLIANCE_PRESCRIPTION_NOT_FOUND"));
        gate(owner, second, List.of(needs), rx).andExpect(jsonPath("$.problemCode").value("COMPLIANCE_PRESCRIPTION_BRANCH_MISMATCH"));

        UUID sale = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update prescription set invoice_id = ?, invoice_number_snapshot = 'INV/26-27/000001' where id = ?", sale, rx));
        gate(owner, branch, List.of(needs), rx).andExpect(jsonPath("$.problemCode").value("COMPLIANCE_PRESCRIPTION_LINKED_ELSEWHERE"));
        mvc.perform(post(GATE).header("Authorization", owner.bearer()).contentType(JSON).content(body(branch, List.of(needs), rx, sale)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.satisfied").value(true));
    }

    @Test
    void theValiditySettingIsOffByDefaultAndWhenOnRefusesAnOldPrescription() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "gate-age", "gate-terms");
        UUID branch = branch(owner);
        UUID needs = item(owner, "Test Flag Tablet", null, true);
        UUID rx = capture(owner, branch);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update prescription set rx_date = current_date - 400 where id = ?", rx));

        gate(owner, branch, List.of(needs), rx).andExpect(jsonPath("$.satisfied").value(true))
                .andExpect(jsonPath("$.validityDays").doesNotExist());
        setting(owner, "compliance.rx_validity_enabled", "true");
        setting(owner, "compliance.rx_validity_days", "180");
        gate(owner, branch, List.of(needs), rx).andExpect(jsonPath("$.satisfied").value(false))
                .andExpect(jsonPath("$.problemCode").value("COMPLIANCE_PRESCRIPTION_EXPIRED"))
                .andExpect(jsonPath("$.validityDays").value(180))
                .andExpect(jsonPath("$.problem").value("This prescription is older than 180 days."));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update prescription set rx_date = current_date - 10 where id = ?", rx));
        gate(owner, branch, List.of(needs), rx).andExpect(jsonPath("$.satisfied").value(true));
    }

    @Test
    void enforceThrowsTheSameCodeAndPassesWhenSatisfied() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "gate-enf", "gate-terms");
        UUID branch = branch(owner);
        UUID needs = item(owner, "Test Flag Tablet", null, true);
        UUID rx = capture(owner, branch);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThatThrownBy(() -> gate.enforce(branch, List.of(needs), null, null)).isInstanceOf(MarunthagamException.class)
                    .hasMessageContaining("need a prescription");
            gate.enforce(branch, List.of(needs), rx, null);
            return null;
        });
    }

    @Test
    void validatesTheBodyAndChecksPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "gate-perm", "gate-terms");
        UUID branch = branch(owner);
        UUID needs = item(owner, "Test Flag Tablet", null, true);
        mvc.perform(post(GATE)).andExpect(status().isUnauthorized());
        mvc.perform(post(GATE).header("Authorization", owner.bearer()).contentType(JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post(GATE).header("Authorization", owner.bearer()).contentType(JSON)
                .content("{\"branchId\":\"" + branch + "\",\"itemIds\":[]}")).andExpect(status().isBadRequest());
        String accountant = bearerFor(staff(owner, "ACCOUNTANT"));
        mvc.perform(post(GATE).header("Authorization", accountant).contentType(JSON).content(body(branch, List.of(needs), null, null)))
                .andExpect(status().isForbidden());
        String cashier = bearerFor(staff(owner, "BILLING_OPERATOR"));
        mvc.perform(post(GATE).header("Authorization", cashier).contentType(JSON).content(body(branch, List.of(needs), null, null)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.required").value(true));
    }

    // ------------------------------------------------------------------ helpers

    private org.springframework.test.web.servlet.ResultActions gate(SignedUp who, UUID branch, List<UUID> items, UUID rx) throws Exception {
        return mvc.perform(post(GATE).header("Authorization", who.bearer()).contentType(JSON).content(body(branch, items, rx, null)));
    }

    private static String body(UUID branch, List<UUID> items, UUID rx, UUID invoice) {
        String ids = items.stream().map(i -> "\"" + i + "\"").reduce((a, b) -> a + "," + b).orElse("");
        return "{\"branchId\":\"" + branch + "\",\"itemIds\":[" + ids + "]"
                + (rx == null ? "" : ",\"prescriptionId\":\"" + rx + "\"")
                + (invoice == null ? "" : ",\"invoiceId\":\"" + invoice + "\"") + "}";
    }

    private void setting(SignedUp who, String key, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())
                on conflict (tenant_id, key) do update set value = excluded.value""", who.tenantId(), key, value));
    }

    private UUID item(SignedUp who, String name, String schedule, Boolean rx) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, schedule, rx_required, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, true, now(), now())""", id, who.tenantId(), name, schedule, rx));
        return id;
    }

    private UUID capture(SignedUp owner, UUID branch) throws Exception {
        String created = mvc.perform(post("/api/v1/prescriptions").header("Authorization", owner.bearer()).contentType(JSON)
                .content("{\"branchId\":\"" + branch + "\",\"schedule\":\"H\",\"rxNumber\":\"RX-SYN-1\",\"patientName\":\"Synthetic Patient\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(created, "$.id"));
    }

    private AppUser staff(SignedUp owner, String role) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                UUID.randomUUID() + "@staff.test", passwordEncoder.encode(PASSWORD), "Synthetic " + role, Set.of(role), Instant.now())));
    }

    private String bearerFor(AppUser user) throws Exception {
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    private UUID secondBranch(SignedUp owner) {
        UUID branch = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                select ?, tenant_id, company_id, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now()
                  from branch where tenant_id = ? limit 1""", branch, owner.tenantId()));
        return branch;
    }

    private UUID branch(SignedUp owner) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Synthetic Test Pharmacy', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())
                    """, company, owner.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())
                    """, branch, owner.tenantId(), company);
            return null;
        });
        return branch;
    }
}
