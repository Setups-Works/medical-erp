package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
 * The document masters (/masters/salesmen, DOC-04) on PostgreSQL 17: salesmen and agents with a commission, transporters
 * with a GSTIN, terms and conditions, narrations and payment modes. Field rules, unique codes and names, If-Match
 * changes, no new version for an unchanged save, audit, the database constraints, permissions and cross-tenant
 * isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class DocumentMasterIntegrationTest {

    private static final String URL = "/api/v1/document-masters";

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

    @Test
    void salesmenWithCommission() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "salesowner", "items-terms");
        call(get(URL + "/salesmen"), o).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0));

        // Code upper-cased, mobile stored as +91, email lower-cased, commission exact; no default list is seeded.
        String created = save(o, "salesmen", "{\"code\":\" rv1 \",\"name\":\"  Ravi   Kumar \",\"mobile\":\"98765 43210\","
                + "\"email\":\"Ravi@Example.test\",\"commissionPercent\":\"2.5\"}").andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.code").value("RV1"))
                .andExpect(jsonPath("$.name").value("Ravi Kumar")).andExpect(jsonPath("$.mobile").value("+919876543210"))
                .andExpect(jsonPath("$.email").value("ravi@example.test"))
                .andExpect(jsonPath("$.commissionPercent").value("2.50")).andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(created, "$.id"));

        // No commission set is allowed and stays empty; a second person with the same name is a different salesman.
        save(o, "salesmen", "{\"code\":\"AG2\",\"name\":\"Meena\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.commissionPercent").doesNotExist()).andExpect(jsonPath("$.mobile").doesNotExist());

        // Field rules: API layer (shape) and service (per-kind) both answer with the field named.
        save(o, "salesmen", "{\"code\":\"X\",\"name\":\"\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        save(o, "salesmen", "{\"name\":\"No code\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_CODE_REQUIRED"));
        save(o, "salesmen", "{\"code\":\"BAD CODE!\",\"name\":\"A\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("code"))
                .andExpect(jsonPath("$.errors[0].message").value("Use 1 to 10 letters or digits."));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"A\",\"mobile\":\"12345\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_MOBILE_INVALID"));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"A\",\"mobile\":\"phone\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("mobile"));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"A\",\"email\":\"not-an-email\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("email"));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"A\",\"commissionPercent\":\"100.01\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_COMMISSION_INVALID"));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"A\",\"commissionPercent\":\"1.234\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("commissionPercent"));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"" + "x".repeat(101) + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_NAME_INVALID"));
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"Tab\\there\"}").andExpect(status().isBadRequest());
        save(o, "salesmen", "{\"code\":\"C1\",\"name\":\"A\",\"commissionPercent\":\"100\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.commissionPercent").value("100.00"));

        // The code is unique in any case.
        save(o, "salesmen", "{\"code\":\"rv1\",\"name\":\"Other\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_SALESMAN_CODE_TAKEN"));

        // Change under If-Match: new version; unchanged keeps it and writes no audit entry; stale and missing are refused.
        putMaster(o, "salesmen", id, 0, "{\"code\":\"RV1\",\"name\":\"Ravi Kumar\",\"commissionPercent\":\"3\",\"active\":true,"
                + "\"mobile\":\"9876543210\",\"email\":\"ravi@example.test\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.commissionPercent").value("3.00"));
        long auditBefore = count(o, "select count(*) from audit_log where entity_type = 'SALESMAN'");
        putMaster(o, "salesmen", id, 1, "{\"code\":\"rv1\",\"name\":\"Ravi  Kumar\",\"commissionPercent\":\"3.0\",\"active\":true,"
                + "\"mobile\":\"+91 9876543210\",\"email\":\"RAVI@example.test\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'SALESMAN'")).isEqualTo(auditBefore);
        putMaster(o, "salesmen", id, 0, "{\"code\":\"RV1\",\"name\":\"Ravi\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/salesmen/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"RV1\",\"name\":\"Ravi\",\"active\":true}"), o)
                .andExpect(status().isPreconditionRequired());
        putMaster(o, "salesmen", id, 1, "{\"code\":\"C1\",\"name\":\"Ravi\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_SALESMAN_CODE_TAKEN"));

        // Never deleted: made inactive, filtered out by active=true, found with q on name or code.
        putMaster(o, "salesmen", id, 1, "{\"code\":\"RV1\",\"name\":\"Ravi Kumar\",\"active\":false,\"commissionPercent\":\"3\","
                + "\"mobile\":\"9876543210\",\"email\":\"ravi@example.test\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        call(get(URL + "/salesmen?active=true"), o).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "/salesmen?q=rv1"), o).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].code").value("RV1"));
        call(get(URL + "/salesmen?q=kum"), o).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "/salesmen?size=1&page=1"), o).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "/salesmen?size=500"), o).andExpect(status().isBadRequest());

        // The audit trail has the create and the two real changes with only the changed values.
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'SALESMAN' and action = 'CREATE'")).isEqualTo(3);
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'SALESMAN' and action = 'UPDATE'")).isEqualTo(2);
        String before = TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject(
                "select before::text from audit_log where entity_type = 'SALESMAN' and action = 'UPDATE' order by at limit 1", String.class));
        assertThat(before).contains("\"commissionPercent\": \"2.50\"").doesNotContain("mobile");

        // The database holds the shape even if the app were bypassed.
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update(
                "update salesman set commission_percent = 101"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update(
                "update salesman set code = lower(code)"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update(
                "update salesman set mobile = '12345'"))).isInstanceOf(Exception.class);
    }

    @Test
    void transportersTermsNarrationsAndPaymentModes() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "docowner", "items-terms");

        // Transporter: GSTIN optional but checked like every GSTIN; the name is unique ignoring case and spaces.
        save(o, "transporters", "{\"name\":\"Speed  Cargo\",\"gstin\":\"33abcde1234f1z7\",\"mobile\":\"09876543210\",\"code\":\"IGNORED\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Speed Cargo"))
                .andExpect(jsonPath("$.gstin").value("33ABCDE1234F1Z7")).andExpect(jsonPath("$.mobile").value("+919876543210"))
                .andExpect(jsonPath("$.code").doesNotExist());
        save(o, "transporters", "{\"name\":\"SPEED CARGO\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_TRANSPORTER_NAME_TAKEN"))
                .andExpect(jsonPath("$.detail").value("A transporter with this name already exists."));
        save(o, "transporters", "{\"name\":\"Bad GST\",\"gstin\":\"33ABCDE1234F1Z8\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_GSTIN_INVALID"));
        save(o, "transporters", "{\"name\":\"Bad GST\",\"gstin\":\"12345\"}").andExpect(status().isBadRequest());
        save(o, "transporters", "{\"name\":\"No GST\"}").andExpect(status().isCreated());

        // Terms and conditions: a title and a text of up to 2000 characters; the text is required.
        save(o, "terms-and-conditions", "{\"name\":\"Return policy\",\"body\":\"Goods once sold are not taken back.\\nExpiry returns within 90 days.\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.body").value("Goods once sold are not taken back.\nExpiry returns within 90 days."));
        save(o, "terms-and-conditions", "{\"name\":\"Empty\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_BODY_REQUIRED"));
        save(o, "terms-and-conditions", "{\"name\":\"Long\",\"body\":\"" + "y".repeat(2001) + "\"}").andExpect(status().isBadRequest());
        save(o, "terms-and-conditions", "{\"name\":\"return POLICY\",\"body\":\"x\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A terms and conditions entry with this title already exists."));

        // Narrations: the text only.
        save(o, "narrations", "{\"name\":\"Being goods sold on credit\"}").andExpect(status().isCreated());
        save(o, "narrations", "{\"name\":\"being GOODS sold on credit\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_NARRATION_NAME_TAKEN"));
        save(o, "narrations", "{\"name\":\"" + "n".repeat(201) + "\"}").andExpect(status().isBadRequest());

        // Payment modes: code and name unique; the name is at most 60 characters; nothing is seeded.
        call(get(URL + "/payment-modes"), o).andExpect(jsonPath("$.totalItems").value(0));
        save(o, "payment-modes", "{\"code\":\"upi\",\"name\":\"UPI\"}").andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("UPI"));
        save(o, "payment-modes", "{\"code\":\"UPI2\",\"name\":\"upi\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_PAYMENT_MODE_NAME_TAKEN"));
        save(o, "payment-modes", "{\"code\":\"upi\",\"name\":\"Other\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_PAYMENT_MODE_CODE_TAKEN"));
        save(o, "payment-modes", "{\"code\":\"LONG\",\"name\":\"" + "p".repeat(61) + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_MASTER_NAME_INVALID"));

        // CASH settles to the cash ledger, any other code to the bank; renaming keeps the ledger, a new code picks it again.
        UUID cash = UUID.fromString(JsonPath.read(save(o, "payment-modes", "{\"code\":\"cash\",\"name\":\"Cash\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));
        assertThat(modeLedger(o, "CASH")).isEqualTo("CASH");
        assertThat(modeLedger(o, "UPI")).isEqualTo("BANK_DEFAULT");
        putMaster(o, "payment-modes", cash, 0, "{\"code\":\"CASH\",\"name\":\"Counter cash\",\"active\":true}").andExpect(status().isOk());
        assertThat(modeLedger(o, "CASH")).isEqualTo("CASH");
        putMaster(o, "payment-modes", cash, 1, "{\"code\":\"CARD\",\"name\":\"Card\",\"active\":true}").andExpect(status().isOk());
        assertThat(modeLedger(o, "CARD")).isEqualTo("BANK_DEFAULT");

        // A list that doesn't exist is a 404, and the kinds don't see each other's rows.
        call(get(URL + "/drivers"), o).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_MASTER_KIND_UNKNOWN"));
        call(get(URL + "/narrations"), o).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "/transporters"), o).andExpect(jsonPath("$.totalItems").value(2));
    }

    private String modeLedger(SignedUp who, String code) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select ledger_system_code from payment_mode where code = ?", String.class, code));
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "mastersa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "mastersb", "items-terms");
        UUID idA = UUID.fromString(JsonPath.read(save(a, "salesmen", "{\"code\":\"A1\",\"name\":\"Asha\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));
        save(a, "payment-modes", "{\"code\":\"CASH\",\"name\":\"Cash\"}").andExpect(status().isCreated());

        // Another business sees none of it, can't change it, and may use the same code and name for its own.
        call(get(URL + "/salesmen"), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/payment-modes"), b).andExpect(jsonPath("$.totalItems").value(0));
        putMaster(b, "salesmen", idA, 0, "{\"code\":\"A1\",\"name\":\"Taken\",\"active\":true}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_SALESMAN_NOT_FOUND"));
        putMaster(b, "payment-modes", idA, 0, "{\"code\":\"A1\",\"name\":\"Taken\",\"active\":true}").andExpect(status().isNotFound());
        save(b, "salesmen", "{\"code\":\"A1\",\"name\":\"Asha\"}").andExpect(status().isCreated());
        call(get(URL + "/salesmen"), a).andExpect(jsonPath("$.totalItems").value(1));
        Long seen = TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForObject("select count(*) from payment_mode", Long.class));
        assertThat(seen).isZero();

        // An accountant can look but not change; a billing operator has neither permission; no token is 401.
        String accountant = staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(URL + "/salesmen").header("Authorization", accountant)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(post(URL + "/salesmen").header("Authorization", accountant).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"Z\",\"name\":\"Zed\"}")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(put(URL + "/salesmen/" + idA).header("Authorization", accountant).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"A1\",\"name\":\"Asha\",\"active\":false}"))
                .andExpect(status().isForbidden());
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL + "/salesmen").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/salesmen")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions save(SignedUp who, String kind, String json) throws Exception {
        return call(post(URL + "/" + kind).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putMaster(SignedUp who, String kind, UUID id, long version, String json) throws Exception {
        return call(put(URL + "/" + kind + "/" + id).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
