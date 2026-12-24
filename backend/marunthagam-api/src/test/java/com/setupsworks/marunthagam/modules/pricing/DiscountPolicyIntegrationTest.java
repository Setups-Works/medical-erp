package com.setupsworks.marunthagam.modules.pricing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Discount-cap policy evaluation on PostgreSQL 17, including tenant isolation and the disabled-by-default setting. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=discount-terms"
})
@AutoConfigureMockMvc
class DiscountPolicyIntegrationTest {

    private static final String POLICY = "/api/v1/pricing/discount-policy/check";
    private static final String CATEGORIES = "/api/v1/item-categories";
    private static final String ITEMS = "/api/v1/items";
    private static final String SETTINGS = "/api/v1/settings";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void categoryAndItemCapsApplyOnlyAfterOwnerEnablesPolicyAndNeverCrossTenants() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "policy-a", "discount-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "policy-b", "discount-terms");

        call(post(POLICY), a.bearer(), "{\"itemId\":\"" + UUID.randomUUID()
                + "\",\"discountPct\":\"100\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.approvalRequired").value(false));

        String category = call(post(CATEGORIES), a.bearer(),
                "{\"kind\":\"CATEGORY\",\"name\":\"Capped\",\"maxDiscountPct\":\"5\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID categoryId = UUID.fromString(JsonPath.read(category, "$.id"));
        String localItem = call(post(ITEMS), a.bearer(),
                "{\"name\":\"Local medicine\",\"categoryId\":\"" + categoryId
                        + "\",\"defaults\":{\"maxDiscountPct\":\"10\"}}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID localItemId = UUID.fromString(JsonPath.read(localItem, "$.item.id"));
        String foreignItem = call(post(ITEMS), b.bearer(), "{\"name\":\"Other tenant medicine\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID foreignItemId = UUID.fromString(JsonPath.read(foreignItem, "$.item.id"));

        UUID foreignPartyId = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', 'Other tenant customer', true, ?, ?)""",
                foreignPartyId, b.tenantId(), now, now));

        enableCaps(a);
        call(post(POLICY), a.bearer(),
                "{\"itemId\":\"" + localItemId + "\",\"discountPct\":\"6\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.maxDiscountPct").value("5.00"))
                .andExpect(jsonPath("$.allowed").value(false)).andExpect(jsonPath("$.approvalRequired").value(true));
        call(post(POLICY), a.bearer(),
                "{\"itemId\":\"" + foreignItemId + "\",\"discountPct\":\"1\"}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_ITEM_NOT_FOUND"));
        call(post(POLICY), a.bearer(),
                "{\"itemId\":\"" + localItemId + "\",\"partyId\":\"" + foreignPartyId
                        + "\",\"discountPct\":\"1\"}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_PARTY_NOT_FOUND"));
    }

    private void enableCaps(SignedUp owner) throws Exception {
        String etag = call(get(SETTINGS), owner.bearer(), null).andReturn().getResponse().getHeader("ETag");
        call(put(SETTINGS).header("If-Match", etag), owner.bearer(),
                "{\"values\":{\"pricing.discount_caps_enabled\":\"true\"}}").andExpect(status().isOk());
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String bearer, String body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request.header("Authorization", bearer));
    }
}
