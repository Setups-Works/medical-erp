package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.catalog.api.UnitConversions;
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
 * Unit conversions (/masters/units/conversions, CAT-17) on PostgreSQL 17: a box holds strips and a strip holds tablets,
 * chains and their totals, one conversion per larger unit, no loops, fractions only into units that allow decimals,
 * If-Match changes, removal, audit, the database constraints, the facade other modules use, permissions and
 * cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class UnitConversionIntegrationTest {

    private static final String URL = "/api/v1/unit-conversions";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    UnitConversions conversions;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void chainsRulesAndTheFacade() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "convowner", "items-terms");
        UUID box = unit(o, "BOX", "Box", false);
        UUID strip = unit(o, "STRIP", "Strip", false);
        UUID tab = unit(o, "TAB", "Tablet", false);
        UUID ml = unit(o, "ML", "Millilitre", true);
        UUID btl = unit(o, "BTL", "Bottle", false);

        call(get(URL), o).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.chains.length()").value(0));

        // 1 box = 10 strips; the answer carries both units and the exact factor.
        String created = add(o, box, strip, "10").andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.fromUnit.code").value("BOX")).andExpect(jsonPath("$.toUnit.name").value("Strip"))
                .andExpect(jsonPath("$.factor").value("10")).andReturn().getResponse().getContentAsString();
        UUID boxStrip = UUID.fromString(JsonPath.read(created, "$.id"));
        add(o, strip, tab, " 10.000 ").andExpect(status().isCreated()).andExpect(jsonPath("$.factor").value("10"));

        // The chain box -> strip -> tablet with each step and the total.
        call(get(URL), o).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.chains.length()").value(1))
                .andExpect(jsonPath("$.chains[0].units[0].code").value("BOX"))
                .andExpect(jsonPath("$.chains[0].units[1].code").value("STRIP"))
                .andExpect(jsonPath("$.chains[0].units[2].code").value("TAB"))
                .andExpect(jsonPath("$.chains[0].factors[0]").value("10")).andExpect(jsonPath("$.chains[0].total").value("100"));

        // Field errors: a bad factor shape, missing units; the service refuses 1 and below.
        add(o, box, btl, "ten").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("factor"))
                .andExpect(jsonPath("$.errors[0].message").value("Enter a number above 1, with up to 3 decimals."));
        add(o, box, btl, "10.1234").andExpect(status().isBadRequest());
        add(o, box, btl, "-5").andExpect(status().isBadRequest());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"factor\":\"5\"}"), o)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(2));
        add(o, box, btl, "1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_FACTOR"));
        add(o, box, box, "5").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_SAME_UNIT"));
        add(o, box, UUID.randomUUID(), "5").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_NOT_FOUND"));

        // One conversion per larger unit; no loops (tablet into box would close the circle).
        add(o, box, btl, "5").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_EXISTS"));
        add(o, tab, box, "5").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_LOOP"));

        // A fraction only into a unit that allows decimals: 1 bottle = 100.5 ml is fine, 1 box = 2.5 strips is not.
        add(o, btl, ml, "100.5").andExpect(status().isCreated()).andExpect(jsonPath("$.factor").value("100.5"));
        UUID carton = unit(o, "CTN", "Carton", false);
        add(o, carton, strip, "2.5").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_FRACTION"));
        add(o, carton, strip, "4").andExpect(status().isCreated());
        call(get(URL), o).andExpect(jsonPath("$.chains.length()").value(3)); // box and carton both end at tablets; bottle to ml

        // An inactive unit can't be used for a new conversion.
        UUID old = unit(o, "OLD", "Old pack", false);
        call(put("/api/v1/units/" + old).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"OLD\",\"name\":\"Old pack\",\"allowsDecimal\":false,\"active\":false}"), o)
                .andExpect(status().isOk());
        add(o, old, tab, "3").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_INACTIVE"));

        // Change the factor under If-Match; unchanged keeps the version and writes no audit; stale and missing are refused.
        putFactor(o, boxStrip, 0, "12").andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.factor").value("12")).andExpect(jsonPath("$.version").value(1));
        long auditBefore = count(o, "select count(*) from audit_log where entity_type = 'UNIT_CONVERSION'");
        putFactor(o, boxStrip, 1, "12.0").andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'UNIT_CONVERSION'")).isEqualTo(auditBefore);
        putFactor(o, boxStrip, 0, "15").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + boxStrip).contentType(MediaType.APPLICATION_JSON).content("{\"factor\":\"15\"}"), o)
                .andExpect(status().isPreconditionRequired());
        putFactor(o, boxStrip, 1, "2.5").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_FRACTION"));
        call(get(URL), o).andExpect(jsonPath("$.chains[?(@.units[0].code == 'BOX')].total").value("120"));

        // The facade other modules use: box to tablet is 12 x 10, strip to box has no answer, same unit is 1.
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            assertThat(conversions.factor(box, tab)).hasValueSatisfying(f -> assertThat(f).isEqualByComparingTo(new BigDecimal("120")));
            assertThat(conversions.factor(box, strip)).hasValueSatisfying(f -> assertThat(f).isEqualByComparingTo(new BigDecimal("12")));
            assertThat(conversions.factor(tab, tab)).hasValueSatisfying(f -> assertThat(f).isEqualByComparingTo(BigDecimal.ONE));
            assertThat(conversions.factor(strip, box)).isEmpty();
            assertThat(conversions.factor(box, ml)).isEmpty();
            return null;
        });

        // Remove one: gone from the list, 404 the second time; the audit trail keeps create, change and removal.
        call(delete(URL + "/" + boxStrip), o).andExpect(status().isNoContent());
        call(delete(URL + "/" + boxStrip), o).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_NOT_FOUND"));
        call(get(URL), o).andExpect(jsonPath("$.items.length()").value(3));
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'UNIT_CONVERSION' and action = 'DELETE'")).isEqualTo(1);
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'UNIT_CONVERSION' and action = 'UPDATE'")).isEqualTo(1);
        String before = TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.queryForObject(
                "select before::text from audit_log where entity_type = 'UNIT_CONVERSION' and action = 'UPDATE'", String.class));
        assertThat(before).contains("\"factor\": \"10.000\"");

        // The database holds the shape even if the app were bypassed.
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update(
                "update unit_conversion set factor = 1"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update(
                "update unit_conversion set to_unit_id = from_unit_id"))).isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "convsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "convsb", "items-terms");
        UUID boxA = unit(a, "BOX", "Box", false);
        UUID stripA = unit(a, "STRIP", "Strip", false);
        UUID idA = UUID.fromString(JsonPath.read(add(a, boxA, stripA, "10").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id"));

        // Another business sees none of it, can't change or remove it, and can't point its own conversion at A's units.
        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.chains.length()").value(0));
        putFactor(b, idA, 0, "20").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CONVERSION_NOT_FOUND"));
        call(delete(URL + "/" + idA), b).andExpect(status().isNotFound());
        UUID boxB = unit(b, "BOX", "Box", false);
        add(b, boxB, stripA, "10").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_NOT_FOUND"));
        call(get(URL), a).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].factor").value("10"));
        // Row level security hides A's rows even without the tenant filter.
        Long seen = TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForObject("select count(*) from unit_conversion", Long.class));
        assertThat(seen).isZero();

        // A billing operator (catalog.item.view only) can read but not add, change or remove; an inventory manager can.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(post(URL).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromUnitId\":\"%s\",\"toUnitId\":\"%s\",\"factor\":\"3\"}".formatted(stripA, boxA)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(put(URL + "/" + idA).header("Authorization", billing).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"factor\":\"11\"}")).andExpect(status().isForbidden());
        mvc.perform(delete(URL + "/" + idA).header("Authorization", billing)).andExpect(status().isForbidden());
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        UUID tabA = unit(a, "TAB", "Tablet", false);
        mvc.perform(post(URL).header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromUnitId\":\"%s\",\"toUnitId\":\"%s\",\"factor\":\"10\"}".formatted(stripA, tabA)))
                .andExpect(status().isCreated());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private UUID unit(SignedUp who, String code, String name, boolean decimal) throws Exception {
        return UUID.fromString(JsonPath.read(call(post("/api/v1/units").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"name\":\"%s\",\"allowsDecimal\":%s}".formatted(code, name, decimal)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions add(SignedUp who, UUID from, UUID to, String factor) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromUnitId\":\"%s\",\"toUnitId\":\"%s\",\"factor\":\"%s\"}".formatted(from, to, factor)), who);
    }

    private ResultActions putFactor(SignedUp who, UUID id, long version, String factor) throws Exception {
        return call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"factor\":\"%s\"}".formatted(factor)), who);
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
