package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** DLV-02: what the two private links show, and when they stop showing it. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=hd-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class DeliveryTrackingIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    private static final String DELIVERY = "/api/v1/sales/delivery";
    private static final String PUBLIC = "/api/v1/public/delivery";

    @Test
    void theCustomerSeesTheRiderOnlyWhileTheOrderIsOut() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "tra", "hd-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "trb", "hd-terms");
        CrossTenantSupport.mainBranch(jdbc, a);
        String branch = JsonPath.read(body(call(get(DELIVERY), a, null)), "$.branches[0].id");
        call(post(DELIVERY + "/riders"), a, "{\"branchId\":\"" + branch + "\",\"name\":\"Rider\",\"phone\":\"9876543210\"}").andExpect(status().isCreated());
        call(post(DELIVERY + "/orders"), a, "{\"branchId\":\"" + branch + "\",\"customerName\":\"Secret Name\",\"phone\":\"9876543211\",\"address\":\"Secret Road\",\"amount\":\"250\",\"cashOnDelivery\":true}").andExpect(status().isCreated());
        String board = body(call(get(DELIVERY).param("branchId", branch), a, null));
        String order = JsonPath.read(board, "$.orders[0].id");
        String rider = JsonPath.read(board, "$.riders[0].id");

        call(post("/api/v1/sales/delivery/orders/{id}/tracking-link", order), b, null).andExpect(status().isNotFound());
        call(post("/api/v1/sales/delivery/riders/{id}/location-link", rider), b, null).andExpect(status().isNotFound());
        String tracking = PUBLIC + "/tracking/" + token(call(post("/api/v1/sales/delivery/orders/{id}/tracking-link", order), a, null));
        String second = PUBLIC + "/tracking/" + token(call(post("/api/v1/sales/delivery/orders/{id}/tracking-link", order), a, null));
        String oldRider = PUBLIC + "/riders/" + token(call(post("/api/v1/sales/delivery/riders/{id}/location-link", rider), a, null));
        String share = PUBLIC + "/riders/" + token(call(post("/api/v1/sales/delivery/riders/{id}/location-link", rider), a, null));
        mvc.perform(get(oldRider)).andExpect(status().isNotFound());
        mvc.perform(get(second)).andExpect(status().isOk());

        String here = "{\"latitude\":13.0826802,\"longitude\":80.2707184}";
        mvc.perform(post(share).contentType(MediaType.APPLICATION_JSON).content(here)).andExpect(status().isOk()).andExpect(jsonPath("$.sharing").value(false));
        move(a, order, "ASSIGNED", rider);
        move(a, order, "OUT", rider);
        mvc.perform(get(tracking)).andExpect(jsonPath("$.status").value("OUT")).andExpect(jsonPath("$.mapUrl").doesNotExist());
        mvc.perform(post(share).contentType(MediaType.APPLICATION_JSON).content(here)).andExpect(jsonPath("$.sharing").value(true));
        String seen = body(mvc.perform(get(tracking)).andExpect(status().isOk()));
        assertThat(seen).contains("13.08268", "80.27072").doesNotContain("Secret", "98765432");
        mvc.perform(post(share).contentType(MediaType.APPLICATION_JSON).content("{\"latitude\":91,\"longitude\":0}")).andExpect(status().isBadRequest());

        move(a, order, "DELIVERED", null);
        mvc.perform(get(tracking)).andExpect(jsonPath("$.status").value("DELIVERED")).andExpect(jsonPath("$.mapUrl").doesNotExist())
                .andExpect(jsonPath("$.amountToPay").doesNotExist());
        mvc.perform(get(share)).andExpect(jsonPath("$.sharing").value(false));
        mvc.perform(delete(share)).andExpect(status().isNoContent());
        call(post("/api/v1/sales/delivery/orders/{id}/tracking-link", order), a, null).andExpect(status().isConflict());
        mvc.perform(get(PUBLIC + "/tracking/" + "0".repeat(32))).andExpect(status().isNotFound());
    }

    private void move(SignedUp who, String order, String to, String rider) throws Exception {
        call(post(DELIVERY + "/orders/" + order + "/status"), who, "{\"status\":\"" + to + "\"" + (rider == null ? "" : ",\"riderId\":\"" + rider + "\"") + "}").andExpect(status().isNoContent());
    }

    private static String token(ResultActions made) throws Exception {
        String url = JsonPath.read(body(made.andExpect(status().isCreated())), "$.url");
        return url.substring(url.indexOf("?t=") + 3);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, SignedUp who, String json) throws Exception {
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request.header("Authorization", who.bearer()));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }
}
