package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
 * The Settings home page (/api/v1/settings, PLT-13) on PostgreSQL 17: grouped read with labels, options and limits from
 * data, partial save with If-Match, the one validation path (unknown key, bad value with the key as the field), the
 * no-op save (no version, no audit), audit before / after, permissions, and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=settings-terms"
})
@AutoConfigureMockMvc
class SettingsPageIntegrationTest {

    private static final String URL = "/api/v1/settings";
    private static final String AUDIT = "select count(*) from audit_log where entity_type = 'SETTINGS'";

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
    void ownerReadsGroupedSettingsAndSavesPartialChanges() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "setown", "settings-terms");

        // Read: groups in the order of the setting_group list, settings in sort order, labels / options from data.
        call(get(URL), owner.bearer(), null).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.groups[*].code").value(contains("STOCK", "PRICING", "PRINTING", "IMPORTS", "COMPLIANCE", "ATTACHMENTS", "PARTIES", "RETURNS", "REPORTS", "BILLING")))
                .andExpect(jsonPath("$.groups[9].label").value("Billing and e-invoices"))
                .andExpect(jsonPath("$.groups[0].label").value("Stock"))
                .andExpect(jsonPath("$.groups[1].label").value("Pricing and rounding"))
                .andExpect(jsonPath("$.groups[0].settings[*].key").value(contains("stock.negative_policy",
                        "stock.fefo_default", "stock.near_expiry_days", "stock.expiry_block_days", "stock.low_stock_alerts",
                        "stock.reserved_blocks_sale", "stock.mrp_increase_allowed", "stock.valuation_method", "reorder.velocity_days", "reorder.lead_time_days", "reorder.cover_days", "party.transport_defaults")))
                .andExpect(jsonPath("$.groups[1].settings[*].key").value(contains("pricing.round_grand_total",
                        "pricing.mrp_inclusive", "pricing.loose_sale", "pricing.max_discount_percent",
                        "pricing.discount_caps_enabled", "pricing.discount_order",
                        "pricing.near_expiry_discount_enabled", "pricing.near_expiry_discount_percent",
                        "pricing.recommend_expiry_weight", "pricing.recommend_margin_weight",
                        "pricing.convert_prescription_items", "pricing.offers_on_prescription_items")))
                .andExpect(jsonPath("$.groups[2].settings[*].key").value(contains("invoice.paper_size",
                        "invoice.header_lines", "invoice.terms", "invoice.bank_details", "invoice.upi_id",
                        "invoice.declaration")))
                .andExpect(jsonPath("$.groups[0].settings[0].label").value("Negative stock"))
                .andExpect(jsonPath("$.groups[0].settings[0].type").value("LIST"))
                .andExpect(jsonPath("$.groups[0].settings[0].listCode").value("negative_stock_policy"))
                .andExpect(jsonPath("$.groups[0].settings[0].options[*].code").value(contains("BLOCK", "WARN")))
                .andExpect(jsonPath("$.groups[0].settings[0].options[0].label").value("Block the sale"))
                .andExpect(jsonPath("$.groups[0].settings[0].value").value("BLOCK"))
                .andExpect(jsonPath("$.groups[0].settings[3].type").value("INTEGER"))
                .andExpect(jsonPath("$.groups[0].settings[3].min").value(0))
                .andExpect(jsonPath("$.groups[0].settings[3].max").value(365))
                .andExpect(jsonPath("$.groups[0].settings[3].defaultValue").value("0"))
                .andExpect(jsonPath("$.groups[0].settings[3].value").value("0"))
                .andExpect(jsonPath("$.groups[0].settings[3].options").isEmpty())
                .andExpect(jsonPath("$.groups[1].settings[1].type").value("BOOLEAN"))
                .andExpect(jsonPath("$.groups[1].settings[1].value").value("true"))
                .andExpect(jsonPath("$.groups[1].settings[4].defaultValue").value("false"))
                .andExpect(jsonPath("$.groups[1].settings[4].value").value("false"))
                .andExpect(jsonPath("$.groups[2].settings[0].options.length()").value(5));

        // If-Match is required; the body is checked against the definitions, key by key.
        call(put(URL), owner.bearer(), "{\"values\":{\"stock.expiry_block_days\":\"30\"}}")
                .andExpect(status().isPreconditionRequired());
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(), "{\"values\":{\"stock.nope\":\"1\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SETTING_UNKNOWN"))
                .andExpect(jsonPath("$.field").value("stock.nope"));
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(), "{\"values\":{\"stock.expiry_block_days\":\"400\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SETTING_INVALID"))
                .andExpect(jsonPath("$.field").value("stock.expiry_block_days"));
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(), "{\"values\":{\"pricing.mrp_inclusive\":\"yes\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("pricing.mrp_inclusive"));
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(), "{\"values\":{\"invoice.paper_size\":\"LETTER\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SETTING_INVALID"));
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(), "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        // One bad key rejects the whole save: the good key next to it is not stored.
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(),
                "{\"values\":{\"stock.near_expiry_days\":\"45\",\"stock.expiry_block_days\":\"-1\"}}")
                .andExpect(status().isBadRequest());
        call(get(URL), owner.bearer(), null).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.groups[0].settings[2].value").value("90"));
        assertThat(count(owner, AUDIT)).isZero();

        // A save changes only what was sent, bumps the version once, and is audited with before / after.
        String saved = call(put(URL).header("If-Match", "\"0\""), owner.bearer(), """
                {"values":{"stock.expiry_block_days":"30","pricing.mrp_inclusive":"false","stock.negative_policy":"BLOCK"}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].settings[3].value").value("30"))
                .andExpect(jsonPath("$.groups[1].settings[1].value").value("false"))
                .andExpect(jsonPath("$.groups[0].settings[0].value").value("BLOCK"))
                .andExpect(jsonPath("$.groups[0].settings[2].value").value("90"))
                .andReturn().getResponse().getContentAsString();
        long v1 = ((Number) JsonPath.read(saved, "$.version")).longValue();
        assertThat(v1).isPositive();
        call(get(URL), owner.bearer(), null).andExpect(jsonPath("$.version").value(v1))
                .andExpect(header().string("ETag", "\"" + v1 + "\""));
        assertThat(count(owner, AUDIT)).isEqualTo(1);
        String before = audit(owner, "before");
        String after = audit(owner, "after");
        // negative_policy was sent with its current value, so it is not a change.
        assertThat(before).contains("\"stock.expiry_block_days\": \"0\"").contains("\"pricing.mrp_inclusive\": \"true\"")
                .doesNotContain("negative_policy");
        assertThat(after).contains("\"stock.expiry_block_days\": \"30\"").contains("\"pricing.mrp_inclusive\": \"false\"");

        // The same save again changes nothing: same version, no new audit entry.
        call(put(URL).header("If-Match", "\"" + v1 + "\""), owner.bearer(),
                "{\"values\":{\"stock.expiry_block_days\":\"30\",\"pricing.mrp_inclusive\":\"false\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(v1));
        // Setting a value back to its default is still a change (a row exists), the next no-op is not.
        assertThat(count(owner, AUDIT)).isEqualTo(1);

        // A stale version (the screen was loaded before the save) is refused and nothing is stored.
        call(put(URL).header("If-Match", "\"0\""), owner.bearer(), "{\"values\":{\"stock.near_expiry_days\":\"45\"}}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(get(URL), owner.bearer(), null).andExpect(jsonPath("$.groups[0].settings[2].value").value("90"));

        // A later change moves the version again.
        call(put(URL).header("If-Match", "\"" + v1 + "\""), owner.bearer(),
                "{\"values\":{\"stock.expiry_block_days\":\"7\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].settings[3].value").value("7"));
        call(get(URL), owner.bearer(), null).andExpect(jsonPath("$.version").value(v1 + 1));
        assertThat(count(owner, AUDIT)).isEqualTo(2);

        // Onboarding's configuration step reads and writes the same values through the same validation.
        call(get("/api/v1/onboarding/configuration"), owner.bearer(), null)
                .andExpect(jsonPath("$['stock.expiry_block_days']").value("7"));
        call(put("/api/v1/onboarding/configuration"), owner.bearer(),
                "{\"settings\":{\"stock.expiry_block_days\":\"999\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SETTING_INVALID"));
    }

    @Test
    void textSettingsAreLimitedAndTheUpiIdIsChecked() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "settxt", "settings-terms");
        call(get(URL), owner.bearer(), null)
                .andExpect(jsonPath("$.groups[2].settings[4].key").value("invoice.upi_id"))
                .andExpect(jsonPath("$.groups[2].settings[4].type").value("TEXT"))
                .andExpect(jsonPath("$.groups[2].settings[4].max").value(100))
                .andExpect(jsonPath("$.groups[2].settings[4].pattern").isNotEmpty())
                .andExpect(jsonPath("$.groups[2].settings[4].value").value(""));
        // Onboarding's step saves the same keys through the same rule.
        call(put("/api/v1/onboarding/configuration"), owner.bearer(),
                "{\"settings\":{\"invoice.upi_id\":\"shop@okbank\",\"invoice.terms\":\"Goods once sold are not taken back.\","
                        + "\"pricing.max_discount_percent\":\"15\",\"pricing.loose_sale\":\"false\"}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['invoice.upi_id']").value("shop@okbank"))
                .andExpect(jsonPath("$['pricing.loose_sale']").value("false"));
        // Not a UPI ID, too long, padded with spaces, a control character, a cap above 100: each rejected with its key.
        for (String bad : new String[] {"{\"invoice.upi_id\":\"not a upi id\"}",
                "{\"invoice.header_lines\":\"" + "x".repeat(201) + "\"}", "{\"invoice.terms\":\" padded \"}",
                "{\"invoice.declaration\":\"a\\u0007b\"}", "{\"pricing.max_discount_percent\":\"101\"}"}) {
            call(put(URL).header("If-Match", "\"" + settingsVersion(owner) + "\""), owner.bearer(),
                    "{\"values\":" + bad + "}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_SETTING_INVALID"));
        }
        // Clearing a text is allowed (that part of the bill is left out).
        call(put(URL).header("If-Match", "\"" + settingsVersion(owner) + "\""), owner.bearer(),
                "{\"values\":{\"invoice.upi_id\":\"\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.groups[2].settings[4].value").value(""));
        // Another business never sees these values.
        SignedUp other = CrossTenantSupport.signUp(mvc, "settxt2", "settings-terms");
        call(get("/api/v1/onboarding/configuration"), other.bearer(), null)
                .andExpect(jsonPath("$['invoice.terms']").value(""))
                .andExpect(jsonPath("$['pricing.loose_sale']").value("true"));
    }

    private long settingsVersion(SignedUp who) throws Exception {
        String body = call(get(URL), who.bearer(), null).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.parse(body).read("$.version", Long.class);
    }

    @Test
    void viewAndManageArePermissionsNotRoles() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "setperm", "settings-terms");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        String pharmacist = staffBearer(owner, "PHARMACIST");
        String admin = staffBearer(owner, "ADMIN");

        // Branch manager: may read, may not change. Pharmacist: neither.
        call(get(URL), manager, null).andExpect(status().isOk());
        call(put(URL).header("If-Match", "\"0\""), manager, "{\"values\":{\"stock.expiry_block_days\":\"5\"}}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(get(URL), pharmacist, null).andExpect(status().isForbidden());
        call(put(URL).header("If-Match", "\"0\""), pharmacist, "{\"values\":{\"stock.expiry_block_days\":\"5\"}}")
                .andExpect(status().isForbidden());
        call(get(URL), null, null).andExpect(status().isUnauthorized());
        call(get(URL), owner.bearer(), null).andExpect(jsonPath("$.groups[0].settings[3].value").value("0"));

        // The admin role may change them.
        call(put(URL).header("If-Match", "\"0\""), admin, "{\"values\":{\"stock.expiry_block_days\":\"5\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].settings[3].value").value("5"));
    }

    @Test
    void anotherTenantsValuesAreNeverVisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "seta", "settings-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "setb", "settings-terms");

        call(put(URL).header("If-Match", "\"0\""), a.bearer(),
                "{\"values\":{\"stock.expiry_block_days\":\"60\",\"invoice.paper_size\":\"A5\"}}")
                .andExpect(status().isOk());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.groups[2].settings[0].value").value("A5"));

        // B still has the defaults and version 0, and its save doesn't see A's version.
        call(get(URL), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.groups[0].settings[3].value").value("0"))
                .andExpect(jsonPath("$.groups[2].settings[0].value").value("A4"));
        call(put(URL).header("If-Match", "\"0\""), b.bearer(), "{\"values\":{\"stock.near_expiry_days\":\"30\"}}")
                .andExpect(status().isOk());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.groups[0].settings[2].value").value("90"));
        // The tenant in a body is not a thing: it is ignored like any unknown member of the request.
        assertThat(count(a, "select count(*) from tenant_setting where tenant_id = '" + b.tenantId() + "'")).isZero();
        assertThat(count(b, "select count(*) from tenant_setting where key = 'invoice.paper_size'")).isZero();
        assertThat(count(a, AUDIT)).isEqualTo(1);
        assertThat(count(b, AUDIT)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String body) throws Exception {
        if (bearer != null) {
            req.header("Authorization", bearer);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req);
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

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private String audit(SignedUp who, String column) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select " + column + "::text from audit_log where entity_type = 'SETTINGS' order by at limit 1",
                String.class));
    }
}
