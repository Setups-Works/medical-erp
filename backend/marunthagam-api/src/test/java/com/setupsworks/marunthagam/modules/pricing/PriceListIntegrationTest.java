package com.setupsworks.marunthagam.modules.pricing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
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
 * Price lists (PRC-02) and a customer group's type and default price list (PTY-12): validation, rates, nothing visible
 * or changeable across businesses. Synthetic data.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PriceListIntegrationTest {

    private static final String URL = "/api/v1/price-lists";
    private static final String GROUPS = "/api/v1/customer-groups";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void priceListsAndGroupDefaults() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "plowner", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "plother", "items-terms");
        UUID item = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, 'Sample tablet', '3004', true, now(), now())""", item, a.tenantId()));

        String res = json(a, post(URL), "{\"name\":\" Hospital  rate \"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Hospital rate")).andReturn().getResponse().getContentAsString();
        String list = JsonPath.read(res, "$.id");
        json(a, post(URL), "{\"name\":\"hospital RATE\"}").andExpect(status().isConflict());
        json(a, put(URL + "/" + list + "/items/" + item), "{\"rate\":\"0\"}").andExpect(status().isBadRequest());
        json(a, put(URL + "/" + list + "/items/" + UUID.randomUUID()), "{\"rate\":\"9\"}")
                .andExpect(status().isNotFound());
        json(a, put(URL + "/" + list + "/items/" + item), "{\"rate\":\"12.5\"}").andExpect(status().isNoContent());
        call(get(URL + "/" + list + "/items").param("q", "tab"), a).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].rate").value("12.50"));

        call(get(URL), b).andExpect(jsonPath("$.priceLists.length()").value(0));
        call(get(URL + "/" + list + "/items"), b).andExpect(status().isNotFound());
        json(b, put(URL + "/" + list + "/items/" + item), "{\"rate\":\"1\"}").andExpect(status().isNotFound());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        call(get(GROUPS + "/options"), a).andExpect(jsonPath("$.types.length()").value(4))
                .andExpect(jsonPath("$.priceLists.length()").value(1));
        json(a, post(GROUPS), group("Wards", "HOSPITAL", list)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.groupType").value("HOSPITAL"))
                .andExpect(jsonPath("$.priceListName").value("Hospital rate"));
        json(a, post(GROUPS), group("Other", "CLUB", list)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_GROUP_TYPE_INVALID"));
        json(b, post(GROUPS), group("Wards", "HOSPITAL", list)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_GROUP_PRICE_LIST_INVALID"));

        call(delete(URL + "/" + list + "/items/" + item), a).andExpect(status().isNoContent());
        call(get(URL), a).andExpect(jsonPath("$.priceLists[0].items").value(0));
    }

    private static String group(String name, String type, String list) {
        return "{\"name\":\"" + name + "\",\"active\":true,\"groupType\":\"" + type
                + "\",\"priceListId\":\"" + list + "\"}";
    }

    private ResultActions json(SignedUp who, MockHttpServletRequestBuilder req, String body) throws Exception {
        return call(req.contentType(MediaType.APPLICATION_JSON).content(body), who);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, "Bearer " + who.accessToken()));
    }
}
