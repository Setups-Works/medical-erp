package com.setupsworks.marunthagam.modules.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;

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

/** DLV-03: fleet records, one charge per PIN code, performance from the history, and nothing across businesses. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=hd-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class DeliveryFleetIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    private static final String FLEET = "/api/v1/sales/fleet";
    private static final String DELIVERY = "/api/v1/sales/delivery";

    @Test
    void keepsAFleetQuotesAnAreaAndCountsTrips() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "fla", "hd-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "flb", "hd-terms");
        CrossTenantSupport.mainBranch(jdbc, a);
        String branch = JsonPath.read(body(call(get(FLEET), a, null)), "$.branches[0].id");
        call(post(FLEET + "/vehicles").param("branchId", branch), a, "{\"name\":\"Scooter\",\"kind\":\"SCOOTER\",\"registrationNo\":\"tn 09 ab 1234\"}").andExpect(status().isCreated());
        call(post(FLEET + "/vehicles").param("branchId", branch), a, "{\"name\":\"Other\",\"kind\":\"SCOOTER\",\"registrationNo\":\"TN09AB1234\"}").andExpect(status().isConflict());
        call(post(FLEET + "/shifts").param("branchId", branch), a, "{\"name\":\"Night\",\"startsAt\":\"20:00\",\"endsAt\":\"02:00\",\"days\":[1,2,3]}").andExpect(status().isCreated());
        call(post(FLEET + "/zones").param("branchId", branch), a, "{\"name\":\"Near\",\"pincodes\":[\"600001\"],\"charge\":\"20\",\"freeFrom\":\"500\"}").andExpect(status().isCreated());
        call(post(FLEET + "/zones").param("branchId", branch), a, "{\"name\":\"Far\",\"pincodes\":[\"600002\",\"600001\"],\"charge\":\"40\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_FLEET_PINCODE_TAKEN"));
        String fleet = body(call(get(FLEET).param("branchId", branch), a, null).andExpect(jsonPath("$.zones.length()").value(1)));
        String vehicle = JsonPath.read(fleet, "$.vehicles[0].id");
        String shift = JsonPath.read(fleet, "$.shifts[0].id");
        String zone = JsonPath.read(fleet, "$.zones[0].id");
        call(post(FLEET + "/riders").param("branchId", branch), a, "{\"name\":\"Rider\",\"phone\":\"9876543210\",\"vehicleId\":\"" + vehicle + "\",\"shiftId\":\"" + shift + "\"}").andExpect(status().isCreated());
        String rider = JsonPath.read(body(call(get(FLEET).param("branchId", branch), a, null)), "$.riders[0].id");

        call(get(DELIVERY + "/quote").param("branchId", branch).param("pincode", "600001").param("amount", "499"), a, null).andExpect(jsonPath("$.charge").value("20.0000"));
        call(get(DELIVERY + "/quote").param("branchId", branch).param("pincode", "600001").param("amount", "500"), a, null).andExpect(jsonPath("$.charge").value("0"));

        call(post(DELIVERY + "/orders"), a, "{\"branchId\":\"" + branch + "\",\"customerName\":\"Sample\",\"phone\":\"9876543211\",\"address\":\"1 Road\",\"amount\":\"250\",\"cashOnDelivery\":true,\"pincode\":\"600001\"}").andExpect(status().isCreated());
        String order = JsonPath.read(body(call(get(DELIVERY).param("branchId", branch), a, null).andExpect(jsonPath("$.orders[0].zoneName").value("Near"))), "$.orders[0].id");
        for (String step : new String[] { "ASSIGNED", "OUT", "FAILED", "ASSIGNED", "OUT", "DELIVERED" }) {
            call(post(DELIVERY + "/orders/" + order + "/status"), a, "{\"status\":\"" + step + "\",\"riderId\":\"" + rider + "\"}").andExpect(status().isNoContent());
        }
        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        call(get(FLEET + "/performance").param("branchId", branch).param("from", today).param("to", today), a, null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].delivered").value(1)).andExpect(jsonPath("$[0].failed").value(1)).andExpect(jsonPath("$[0].cashHeld").value("250.0000"));

        // Changes raise the version; an area may keep its own PIN code.
        call(put("/api/v1/sales/fleet/zones/{id}", zone).header("If-Match", "\"0\""), a, "{\"name\":\"Nearby\",\"pincodes\":[\"600001\",\"600003\"],\"charge\":\"25\",\"freeFrom\":\"0\"}").andExpect(status().isNoContent());
        call(put("/api/v1/sales/fleet/shifts/{id}", shift).header("If-Match", "\"0\""), a, "{\"name\":\"Night\",\"startsAt\":\"21:30\",\"endsAt\":\"02:00\",\"days\":[7,1,1],\"active\":false}").andExpect(status().isNoContent());
        call(post(FLEET + "/riders").param("branchId", branch), a, "{\"name\":\"Twin\",\"phone\":\"9876543210\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_FLEET_TAKEN"));
        call(get(FLEET).param("branchId", branch), a, null).andExpect(jsonPath("$.zones[0].name").value("Nearby")).andExpect(jsonPath("$.zones[0].version").value(1))
                .andExpect(jsonPath("$.zones[0].pincodes.length()").value(2)).andExpect(jsonPath("$.zones[0].freeFrom").doesNotExist())
                .andExpect(jsonPath("$.shifts[0].startsAt").value("21:30")).andExpect(jsonPath("$.shifts[0].days.length()").value(2))
                .andExpect(jsonPath("$.shifts[0].active").value(false)).andExpect(jsonPath("$.riders[0].onShift").doesNotExist());

        // The other business finds nothing.
        call(get(FLEET).param("branchId", branch), b, null).andExpect(status().isNotFound());
        call(get(FLEET + "/performance").param("branchId", branch).param("from", today).param("to", today), b, null).andExpect(status().isNotFound());
        call(get(DELIVERY + "/quote").param("branchId", branch).param("pincode", "600001"), b, null).andExpect(status().isNotFound());
        call(put("/api/v1/sales/fleet/vehicles/{id}", vehicle).header("If-Match", "\"0\""), b, "{\"name\":\"x\",\"kind\":\"SCOOTER\"}").andExpect(status().isNotFound());
        call(put("/api/v1/sales/fleet/shifts/{id}", shift).header("If-Match", "\"0\""), b, "{\"name\":\"x\",\"startsAt\":\"09:00\",\"endsAt\":\"10:00\",\"days\":[1]}").andExpect(status().isNotFound());
        call(put("/api/v1/sales/fleet/zones/{id}", zone).header("If-Match", "\"0\""), b, "{\"name\":\"x\",\"pincodes\":[\"600009\"],\"charge\":\"1\"}").andExpect(status().isNotFound());
        call(put("/api/v1/sales/fleet/riders/{id}", rider).header("If-Match", "\"0\""), b, "{\"name\":\"x\",\"phone\":\"9876543219\"}").andExpect(status().isNotFound());
        call(put("/api/v1/sales/fleet/vehicles/{id}", vehicle).header("If-Match", "\"5\""), a, "{\"name\":\"x\",\"kind\":\"SCOOTER\"}").andExpect(status().isConflict());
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
