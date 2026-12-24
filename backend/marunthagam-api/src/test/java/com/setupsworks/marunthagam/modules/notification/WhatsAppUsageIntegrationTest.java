package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** WhatsApp usage and cost (NTF-08) on PostgreSQL 17: templates, rates, categories, cost, the monthly cap and its alert, permissions and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=wa-terms",
        "meno.whatsapp.provider=log"
})
@AutoConfigureMockMvc
class WhatsAppUsageIntegrationTest {

    private static final String URL = "/api/v1/whatsapp-usage";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private WhatsAppSender sender;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private void send(SignedUp who, String template) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            sender.send(new WhatsAppSender.OutgoingWhatsApp("+919876543210", template, List.of("x"), "hello"));
            return null;
        });
    }

    private static String tpl(UUID id, String name, String category, String status, String reason) {
        return "{\"id\":\"%s\",\"name\":\"%s\",\"language\":\"en\",\"category\":\"%s\",\"status\":\"%s\",\"rejectionReason\":%s}".formatted(id, name, category, status, reason == null ? "null" : "\"" + reason + "\"");
    }

    @Test
    void templatesRatesAndCostsFollowTheCategoryOfEachMessage() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "wausage", "wa-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "wausage2", "wa-terms");
        String b = owner.bearer();

        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.messages").value(0)).andExpect(jsonPath("$.cost").value("0.00")).andExpect(jsonPath("$.providerOn").value(true)).andExpect(jsonPath("$.cap.state").value("NONE"))
                .andExpect(jsonPath("$.categories.length()").value(4)).andExpect(jsonPath("$.canManage").value(true));
        call(get(URL + "?month=2099-01"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("month"));
        call(get(URL + "?month=junk"), b).andExpect(status().isBadRequest());

        // Templates: rules, add, repeat, duplicate, change, remove.
        UUID promo = UUID.randomUUID();
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(promo, "Bad Name", "MARKETING", "APPROVED", null)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("name"));
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(promo, "promo_offer", "NEWS", "APPROVED", null)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("category"));
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(promo, "promo_offer", "MARKETING", "APPROVED", "why")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("rejectionReason"));
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(promo, "promo_offer", "MARKETING", "APPROVED", null)), b).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("APPROVED"));
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(promo, "promo_offer", "MARKETING", "APPROVED", null)), b).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(promo.toString()));
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(UUID.randomUUID(), "promo_offer", "MARKETING", "DRAFT", null)), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WHATSAPP_TEMPLATE_EXISTS"));
        UUID temp = UUID.randomUUID();
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(temp, "old_notice", "UTILITY", "PENDING", null)), b).andExpect(status().isCreated());
        String v = JsonPath.<java.util.List<Object>>read(call(get(URL + "/templates"), b).andExpect(jsonPath("$.length()").value(2)).andReturn().getResponse().getContentAsString(), "$[?(@.name=='old_notice')].version").get(0).toString();
        call(put(URL + "/templates/" + temp).contentType(MediaType.APPLICATION_JSON).content(tpl(temp, "old_notice", "UTILITY", "REJECTED", "Wording not allowed")), b).andExpect(status().isPreconditionRequired());
        call(put(URL + "/templates/" + temp).header("If-Match", "\"" + (Long.parseLong(v) + 4) + "\"").contentType(MediaType.APPLICATION_JSON).content(tpl(temp, "old_notice", "UTILITY", "REJECTED", "Wording not allowed")), b).andExpect(status().isConflict());
        call(put(URL + "/templates/" + temp).header("If-Match", "\"" + v + "\"").contentType(MediaType.APPLICATION_JSON).content(tpl(temp, "old_notice", "UTILITY", "REJECTED", "Wording not allowed")), b).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.rejectionReason").value("Wording not allowed"));
        call(delete(URL + "/templates/" + temp), b).andExpect(status().isNoContent());
        call(delete(URL + "/templates/" + temp), b).andExpect(status().isNotFound());

        // No rate yet: messages count, cost is 0 and the page says the rates are missing.
        send(owner, "promo_offer");
        call(get(URL), b).andExpect(jsonPath("$.messages").value(1)).andExpect(jsonPath("$.ratesMissing").value(true)).andExpect(jsonPath("$.cost").value("0.00"));

        // Rates: rules, then cost follows the category of each message.
        call(put(URL + "/rates").contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"MARKETING\",\"rate\":\"-1\"}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("rate"));
        call(put(URL + "/rates").contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"NEWS\",\"rate\":\"1\"}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("category"));
        call(put(URL + "/rates").contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"MARKETING\",\"rate\":\"0.5000\"}"), b).andExpect(status().isOk()).andExpect(jsonPath("$[0].rate").value("0.5000"));
        call(put(URL + "/rates").contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"UTILITY\",\"rate\":\"0.1000\"}"), b).andExpect(status().isOk());
        send(owner, "promo_offer");
        send(owner, "invoice_ready");
        call(get(URL), b).andExpect(jsonPath("$.messages").value(3)).andExpect(jsonPath("$.cost").value("0.60")).andExpect(jsonPath("$.ratesMissing").value(false))
                .andExpect(jsonPath("$.byCategory[?(@.key=='MARKETING')].messages").value(org.hamcrest.Matchers.contains(2))).andExpect(jsonPath("$.byCategory[?(@.key=='MARKETING')].cost").value(org.hamcrest.Matchers.contains("0.50")))
                .andExpect(jsonPath("$.byCategory[?(@.key=='UTILITY')].cost").value(org.hamcrest.Matchers.contains("0.10"))).andExpect(jsonPath("$.byBranch[0].label").value("No branch")).andExpect(jsonPath("$.byTemplate.length()").value(2));
        call(get(URL + "/messages?size=2"), b).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.items[0].to").value("******3210"));
        call(get(URL + "/messages?status=BOGUS"), b).andExpect(status().isBadRequest());
        call(get(URL + "/rates"), b).andExpect(jsonPath("$.length()").value(2));

        // Another business sees none of it.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.messages").value(0)).andExpect(jsonPath("$.cost").value("0.00"));
        call(get(URL + "/templates"), other.bearer()).andExpect(jsonPath("$.length()").value(0));
        call(get(URL + "/rates"), other.bearer()).andExpect(jsonPath("$.length()").value(0));
        call(put(URL + "/templates/" + promo).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(tpl(promo, "promo_offer", "MARKETING", "PAUSED", null)), other.bearer()).andExpect(status().isNotFound());
        call(delete(URL + "/templates/" + promo), other.bearer()).andExpect(status().isNotFound());
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'WHATSAPP_USAGE'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(6L);
    }

    @Test
    void theMonthlyCapAlertsOnceThenStopsTheMessages() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "wacap", "wa-terms");
        String b = owner.bearer();
        call(put(URL + "/cap").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":-1,\"monthlyCost\":\"0\",\"alertPercent\":50}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("monthlyMessages"));
        call(put(URL + "/cap").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":3,\"monthlyCost\":\"x\",\"alertPercent\":50}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("monthlyCost"));
        call(put(URL + "/cap").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":3,\"monthlyCost\":\"0\",\"alertPercent\":0}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("alertPercent"));
        String saved = call(put(URL + "/cap").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":3,\"monthlyCost\":\"0\",\"alertPercent\":50}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("OK")).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(saved, "$.cap.version")).longValue();
        call(put(URL + "/cap").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":3,\"monthlyCost\":\"0\",\"alertPercent\":50}"), b).andExpect(status().isConflict());
        call(put(URL + "/cap").header("If-Match", "\"" + (version + 3) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":3,\"monthlyCost\":\"0\",\"alertPercent\":50}"), b).andExpect(status().isConflict());

        send(owner, "a_one");
        call(get(URL), b).andExpect(jsonPath("$.cap.state").value("OK"));
        send(owner, "a_two");
        call(get(URL), b).andExpect(jsonPath("$.cap.state").value("ALERT")).andExpect(jsonPath("$.cap.percentUsed").value(66));
        assertThat(notices(owner)).isEqualTo(1L);
        send(owner, "a_three");
        call(get(URL), b).andExpect(jsonPath("$.cap.state").value("LIMIT"));
        assertThat(notices(owner)).isEqualTo(2L);
        // At the cap nothing more goes: the message is recorded as BLOCKED, and no second alert is made.
        send(owner, "a_four");
        call(get(URL), b).andExpect(jsonPath("$.sent").value(3)).andExpect(jsonPath("$.blocked").value(1));
        call(get(URL + "/messages?status=BLOCKED"), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].reason").value("The monthly WhatsApp cap was reached."));
        assertThat(notices(owner)).isEqualTo(2L);
        // Raising the cap lets them go again.
        call(put(URL + "/cap").header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":0,\"monthlyCost\":\"0\",\"alertPercent\":50}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("NONE"));
        send(owner, "a_five");
        call(get(URL), b).andExpect(jsonPath("$.sent").value(4));
    }

    @Test
    void onlyTheOwnerSeesAndChangesIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "waperm", "wa-terms");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL), manager).andExpect(status().isForbidden());
        call(get(URL + "/messages"), manager).andExpect(status().isForbidden());
        call(get(URL + "/templates"), manager).andExpect(status().isForbidden());
        call(get(URL + "/rates"), manager).andExpect(status().isForbidden());
        call(post(URL + "/templates").contentType(MediaType.APPLICATION_JSON).content(tpl(UUID.randomUUID(), "x_y", "UTILITY", "DRAFT", null)), manager).andExpect(status().isForbidden());
        call(put(URL + "/rates").contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"UTILITY\",\"rate\":\"1\"}"), manager).andExpect(status().isForbidden());
        call(put(URL + "/cap").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyMessages\":1,\"monthlyCost\":\"0\",\"alertPercent\":50}"), manager).andExpect(status().isForbidden());
    }

    private long notices(SignedUp owner) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from notification where tenant_id = ? and kind = 'WHATSAPP_CAP'", Long.class, owner.tenantId()));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
