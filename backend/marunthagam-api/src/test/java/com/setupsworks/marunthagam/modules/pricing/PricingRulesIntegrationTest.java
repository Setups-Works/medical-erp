package com.setupsworks.marunthagam.modules.pricing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Margin price rules (PRC-03), company-wise discounts (PRC-11) and the customer rate check on /wholesale/pricing: validation, the most specific rule, an explicit list
 * rate winning, discount overlap, the audit trail, permissions and another business. Synthetic data.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PricingRulesIntegrationTest {

    private static final String LISTS = "/api/v1/price-lists";
    private static final String RULES = "/api/v1/price-rules";
    private static final String DISC = "/api/v1/company-discounts";
    private static final String CHECK = "/api/v1/pricing/rate-check";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @SuppressWarnings("unchecked")
    @Test
    void marginRulesCompanyDiscountsAndTheRateCheck() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "prule", "items-terms");
        UUID mfr = Uuids.v7();
        UUID otherMfr = Uuids.v7();
        UUID amox = Uuids.v7();
        UUID cetri = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID company = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, o.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, o.tenantId(), company);
            jdbc.update("insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Acme Pharma', true, now(), now())", mfr, o.tenantId());
            jdbc.update("insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Other Labs', true, now(), now())", otherMfr, o.tenantId());
            jdbc.update("insert into item (id, tenant_id, name, hsn_code, manufacturer_id, is_active, created_at, updated_at) values (?, ?, 'Amoxicillin 250', '3004', ?, true, now(), now())", amox, o.tenantId(), mfr);
            jdbc.update("insert into item (id, tenant_id, name, hsn_code, manufacturer_id, is_active, created_at, updated_at) values (?, ?, 'Cetirizine 10', '3004', ?, true, now(), now())", cetri, o.tenantId(), otherMfr);
            return null;
        });
        // Stock: Amoxicillin MRP 100 cost 60; Cetirizine MRP 40 cost 50 (a mark-up over cost would pass the MRP).
        insertBatch(o, branch, amox, "100", "60");
        insertBatch(o, branch, cetri, "40", "50");
        String list = JsonPath.read(json(o, post(LISTS), "{\"name\":\"Retailer A\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String group = JsonPath.read(json(o, post("/api/v1/customer-groups"), "{\"name\":\"Retailers A\",\"active\":true,\"groupType\":\"RETAILER\",\"priceListId\":\"" + list + "\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        UUID customer = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, party_group_id, created_at, updated_at) values (?, ?, 'RETAILER', 'Gamma Medicals', true, ?::uuid, now(), now())",
                customer, o.tenantId(), group));

        // Rules: validation first.
        json(o, post(RULES), rule(list, "ALL", null, "MRP_LESS_PCT", "100")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_RULE_PCT_INVALID"));
        json(o, post(RULES), rule(list, "ALL", null, "SIDEWAYS", "10")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_RULE_KIND_INVALID"));
        json(o, post(RULES), rule(list, "SOME", null, "MRP_LESS_PCT", "10")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_RULE_SCOPE_INVALID"));
        json(o, post(RULES), rule(UUID.randomUUID().toString(), "ALL", null, "MRP_LESS_PCT", "10")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_PRICE_LIST_NOT_FOUND"));
        json(o, post(RULES), rule(list, "ITEM", UUID.randomUUID().toString(), "MRP_LESS_PCT", "10")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_ITEM_NOT_FOUND"));
        json(o, post(RULES), rule(list, "MANUFACTURER", UUID.randomUUID().toString(), "MRP_LESS_PCT", "10")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_MANUFACTURER_NOT_FOUND"));

        // PTR = MRP - 20% for everything; cost + 10% for Other Labs' medicines (capped at the MRP); an explicit rate on one medicine later.
        String all = JsonPath.read(json(o, post(RULES), rule(list, "ALL", null, "MRP_LESS_PCT", "20")).andExpect(status().isCreated()).andExpect(jsonPath("$.description").value("MRP less 20%")).andReturn().getResponse().getContentAsString(), "$.id");
        json(o, post(RULES), rule(list, "ALL", null, "MRP_LESS_PCT", "15")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRICING_RULE_DUPLICATE"));
        json(o, post(RULES), rule(list, "MANUFACTURER", otherMfr.toString(), "COST_PLUS_PCT", "10")).andExpect(status().isCreated());

        call(get(CHECK).param("customerId", customer.toString()).param("itemId", amox.toString()), o).andExpect(status().isOk()).andExpect(jsonPath("$.source").value("MARGIN_RULE")).andExpect(jsonPath("$.rate").value("80"))
                .andExpect(jsonPath("$.mrp").value("100")).andExpect(jsonPath("$.priceListName").value("Retailer A")).andExpect(jsonPath("$.manufacturerName").value("Acme Pharma")).andExpect(jsonPath("$.ruleDescription").value("MRP less 20%"));
        // Cetirizine: the manufacturer's cost + 10% = 55 would be above the MRP 40, so the rate is the MRP.
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", cetri.toString()), o).andExpect(jsonPath("$.source").value("MARGIN_RULE")).andExpect(jsonPath("$.rate").value("40"));
        // An explicit list rate always wins.
        json(o, put(LISTS + "/" + list + "/items/" + amox), "{\"rate\":\"70\"}").andExpect(status().isNoContent());
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", amox.toString()), o).andExpect(jsonPath("$.source").value("LIST")).andExpect(jsonPath("$.rate").value("70"));
        // A rule for one medicine beats the general one.
        String one = JsonPath.read(json(o, post(RULES), rule(list, "ITEM", cetri.toString(), "MRP_LESS_PCT", "5")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", cetri.toString()), o).andExpect(jsonPath("$.rate").value("38"));

        // Update under If-Match, switch off; a switched-off rule no longer applies.
        json(o, put(RULES + "/" + one).header("If-Match", "\"0\""), "{\"kind\":\"MRP_LESS_PCT\",\"pct\":\"10\",\"active\":true}").andExpect(status().isOk()).andExpect(jsonPath("$.description").value("MRP less 10% for Cetirizine 10"));
        json(o, put(RULES + "/" + one).header("If-Match", "\"0\""), "{\"kind\":\"MRP_LESS_PCT\",\"pct\":\"10\",\"active\":true}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(put(RULES + "/" + one).header("Authorization", o.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"MRP_LESS_PCT\",\"pct\":\"10\",\"active\":true}")).andExpect(status().isPreconditionRequired());
        json(o, put(RULES + "/" + one).header("If-Match", "\"1\""), "{\"kind\":\"MRP_LESS_PCT\",\"pct\":\"10\",\"active\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", cetri.toString()), o).andExpect(jsonPath("$.rate").value("40"));
        call(get(RULES).param("priceListId", list).param("status", "ACTIVE"), o).andExpect(jsonPath("$.totalItems").value(2));
        call(get(RULES).param("status", "NOPE"), o).andExpect(status().isBadRequest());
        assertThat(all).isNotBlank();

        // Company discounts: validation, overlap, the rule for the rate level over the general one, dates.
        json(o, post(DISC), disc(mfr.toString(), null, "0", null, null)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_DISCOUNT_INVALID"));
        json(o, post(DISC), disc(UUID.randomUUID().toString(), null, "5", null, null)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_MANUFACTURER_NOT_FOUND"));
        json(o, post(DISC), disc(mfr.toString(), null, "5", "2026-12-10", "2026-12-01")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_DATES_INVALID"));
        String general = JsonPath.read(json(o, post(DISC), disc(mfr.toString(), null, "5", null, null)).andExpect(status().isCreated()).andExpect(jsonPath("$.discountPct").value("5.00")).andReturn().getResponse().getContentAsString(), "$.id");
        json(o, post(DISC), disc(mfr.toString(), null, "6", null, null)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRICING_COMPANY_DISCOUNT_OVERLAP"));
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", amox.toString()), o).andExpect(jsonPath("$.companyDiscountPct").value("5"));
        json(o, post(DISC), disc(mfr.toString(), list, "8.5", null, null)).andExpect(status().isCreated());
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", amox.toString()), o).andExpect(jsonPath("$.companyDiscountPct").value("8.5"));
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", cetri.toString()), o).andExpect(jsonPath("$.companyDiscountPct").doesNotExist());
        json(o, put(DISC + "/" + general).header("If-Match", "\"0\""), "{\"discountPct\":\"7\",\"active\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(DISC).param("status", "ACTIVE"), o).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].priceListName").value("Retailer A"));
        // The sales order's rate lookup follows the same rules.
        call(get("/api/v1/sales-orders/customer-terms/" + customer + "/rate").param("itemId", amox.toString()), o).andExpect(jsonPath("$.rate").value("70")).andExpect(jsonPath("$.companyDiscountPct").value("8.5")).andExpect(jsonPath("$.source").value("LIST"));
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where entity_type in ('PRICE_RULE', 'COMPANY_DISCOUNT')", Integer.class))).isGreaterThanOrEqualTo(8);

        // Another business sees nothing and can't reach this one's lists or rules; the wrong role is refused.
        SignedUp other = CrossTenantSupport.signUp(mvc, "pruleother", "items-terms");
        call(get(RULES), other).andExpect(jsonPath("$.totalItems").value(0));
        call(get(DISC), other).andExpect(jsonPath("$.totalItems").value(0));
        json(other, post(RULES), rule(list, "ALL", null, "MRP_LESS_PCT", "10")).andExpect(status().isNotFound());
        json(other, put(RULES + "/" + all).header("If-Match", "\"0\""), "{\"kind\":\"MRP_LESS_PCT\",\"pct\":\"1\",\"active\":true}").andExpect(status().isNotFound());
        call(get(CHECK).param("customerId", customer.toString()).param("itemId", amox.toString()), other).andExpect(status().isNotFound());
        mvc.perform(get(RULES)).andExpect(status().isUnauthorized());
        assertThat((List<String>) JsonPath.read(call(get(RULES), o).andReturn().getResponse().getContentAsString(), "$.items[*].scopeType")).contains("ALL", "MANUFACTURER", "ITEM");
    }

    private void insertBatch(SignedUp o, UUID branch, UUID item, String mrp, String cost) {
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 365, ?::numeric, ?::numeric, ?::numeric, 'ACTIVE', now(), now())",
                Uuids.v7(), o.tenantId(), branch, item, mrp, cost, cost));
    }

    private static String rule(String list, String scope, String scopeId, String kind, String pct) {
        return "{\"priceListId\":\"" + list + "\",\"scopeType\":\"" + scope + "\"" + (scopeId == null ? "" : ",\"scopeId\":\"" + scopeId + "\"") + ",\"kind\":\"" + kind + "\",\"pct\":\"" + pct + "\"}";
    }

    private static String disc(String mfr, String list, String pct, String from, String to) {
        return "{\"manufacturerId\":\"" + mfr + "\"" + (list == null ? "" : ",\"priceListId\":\"" + list + "\"") + ",\"discountPct\":\"" + pct + "\"" + (from == null ? "" : ",\"validFrom\":\"" + from + "\"") + (to == null ? "" : ",\"validTo\":\"" + to + "\"") + "}";
    }

    private ResultActions json(SignedUp who, MockHttpServletRequestBuilder req, String body) throws Exception {
        return call(req.contentType(MediaType.APPLICATION_JSON).content(body), who);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, "Bearer " + who.accessToken()));
    }
}
