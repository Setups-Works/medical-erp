package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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

/** Customer groups (PTY-12) and opening balances (PTY-10) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyGroupAndOpeningIntegrationTest {

    private static final String GROUPS = "/api/v1/customer-groups";
    private static final String PARTY = "/api/v1/parties/{id}";
    private static final String HOSPITALS = "{\"name\":\"Hospitals\",\"discountPct\":\"5\",\"maxDiscountPct\":\"8\","
            + "\"creditLimit\":\"50000\",\"creditDays\":30,\"active\":true}";

    @Test
    void groupsAreAddedChangedAndChecked() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grpown", "items-terms");
        String made = call(post(GROUPS), owner.bearer(), HOSPITALS).andExpect(status().isCreated())
                .andExpect(jsonPath("$.discountPct").value("5.00"))
                .andExpect(jsonPath("$.maxDiscountPct").value("8.00"))
                .andExpect(jsonPath("$.creditLimit").value("50000.00")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        call(post(GROUPS), owner.bearer(), "{\"name\":\"hospitals\",\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_GROUP_NAME_TAKEN"));
        for (String bad : new String[] { "{\"name\":\"X\",\"discountPct\":\"101\",\"active\":true}",
                "{\"name\":\"X\",\"maxDiscountPct\":\"101\",\"active\":true}",
                "{\"name\":\"X\",\"creditLimit\":\"-1\",\"active\":true}",
                "{\"name\":\"X\",\"creditDays\":366,\"active\":true}", "{\"name\":\"\",\"active\":true}" }) {
            call(post(GROUPS), owner.bearer(), bad).andExpect(status().isBadRequest());
        }
        call(put(GROUPS + "/" + id).header("If-Match", "\"0\""), owner.bearer(),
                "{\"name\":\"Hospitals\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1)).andExpect(jsonPath("$.discountPct").doesNotExist());
        call(put(GROUPS + "/" + id).header("If-Match", "\"0\""), owner.bearer(), HOSPITALS)
                .andExpect(status().isConflict());
        // A switched-off group takes no new customers.
        UUID customer = party(owner, "CUSTOMER", "Ravi");
        call(put(path(customer, "group")).header("If-Match", "\"0\""), owner.bearer(), "{\"groupId\":\"" + id + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_GROUP_INACTIVE"));
    }

    @Test
    void groupMembershipOpeningBalanceAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "grpa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "grpb", "items-terms");
        UUID customer = party(a, "CUSTOMER", "Ravi");
        UUID supplier = party(a, "SUPPLIER", "Anand Pharma");
        String group = JsonPath.read(call(post(GROUPS), a.bearer(), HOSPITALS).andReturn().getResponse()
                .getContentAsString(), "$.id");
        String join = "{\"groupId\":\"" + group + "\"}";

        call(put(path(customer, "group")).header("If-Match", "\"0\""), a.bearer(), join).andExpect(status().isOk())
                .andExpect(jsonPath("$.groupName").value("Hospitals"));
        call(get(GROUPS), a.bearer(), null).andExpect(jsonPath("$.groups[0].customers").value(1));
        call(put(path(supplier, "group")).header("If-Match", "\"0\""), a.bearer(), join)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_GROUP_CUSTOMERS_ONLY"));

        call(put(path(supplier, "opening-balance")).header("If-Match", "\"0\""), a.bearer(),
                "{\"amount\":\"1250.5\",\"side\":\"CR\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance").value("1250.50")).andExpect(jsonPath("$.version").value(1));
        call(put(path(supplier, "opening-balance")).header("If-Match", "\"1\""), a.bearer(), "{\"amount\":\"10\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_OPENING_SIDE_REQUIRED"));
        call(put(path(supplier, "opening-balance")).header("If-Match", "\"1\""), a.bearer(), "{\"amount\":\"0\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.openingSide").doesNotExist());

        // Another business: 404 for the party, nothing in its group list, and it cannot use A's group.
        call(get(path(customer, "terms")), b.bearer(), null).andExpect(status().isNotFound());
        call(put(path(supplier, "opening-balance")).header("If-Match", "\"2\""), b.bearer(),
                "{\"amount\":\"1\",\"side\":\"DR\"}").andExpect(status().isNotFound());
        call(get(GROUPS), b.bearer(), null).andExpect(jsonPath("$.groups").isEmpty());
        UUID theirs = party(b, "CUSTOMER", "Other");
        call(put(path(theirs, "group")).header("If-Match", "\"0\""), b.bearer(), join)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_GROUP_NOT_FOUND"));

        String billing = staffBearer(a, "BILLING_OPERATOR");
        call(get(GROUPS), billing, null).andExpect(status().isForbidden());
        call(get(path(customer, "terms")), billing, null).andExpect(status().isOk());
        call(get(path(supplier, "terms")), billing, null).andExpect(status().isForbidden());
        call(put(path(customer, "opening-balance")).header("If-Match", "\"1\""), billing,
                "{\"amount\":\"5\",\"side\":\"DR\"}").andExpect(status().isForbidden());
    }

    @Test
    void defaultDiscountsAreCheckedStoredAndCopiedWithTheGroupAsFallback() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "discpa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "discpb", "items-terms");
        String group = JsonPath.read(call(post(GROUPS), a.bearer(), HOSPITALS).andReturn().getResponse()
                .getContentAsString(), "$.id");
        UUID customer = party(a, "CUSTOMER", "Discount Hospital");
        call(put(path(customer, "/group")).header("If-Match", "\"0\""), a.bearer(), "{\"groupId\":\"" + group + "\"}")
                .andExpect(status().isOk());

        // Nothing of its own yet: the group's 5% is what a document copies.
        call(get(path(customer, "/terms")), a.bearer(), null).andExpect(jsonPath("$.discountPct").doesNotExist())
                .andExpect(jsonPath("$.groupDiscountPct").value("5.00"));
        var from = TenantContext.callAs(a.tenantId(), a.userId(), () -> discounts.of(a.tenantId(), customer));
        assertThat(from.orElseThrow().discountPct()).isEqualByComparingTo("5");
        assertThat(from.orElseThrow().maxDiscountPct()).isEqualByComparingTo("8");

        String url = path(customer, "/discounts");
        for (String bad : new String[] { "101", "-1", "1.234", "ten" }) {
            call(put(url).header("If-Match", "\"1\""), a.bearer(), "{\"discountPct\":\"" + bad + "\"}")
                    .andExpect(status().isBadRequest());
        }
        call(put(url).header("If-Match", "\"1\""), a.bearer(),
                "{\"discountPct\":\"12.5\",\"cashDiscountPct\":\"2\",\"specialDiscountPct\":\"0\",\"maxDiscountPct\":\"6\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.discountPct").value("12.50"))
                .andExpect(jsonPath("$.maxDiscountPct").value("6.00"))
                .andExpect(jsonPath("$.cashDiscountPct").value("2.00"))
                .andExpect(jsonPath("$.specialDiscountPct").value("0.00"));
        call(put(url).header("If-Match", "\"1\""), a.bearer(), "{}").andExpect(status().isConflict());
        var own = TenantContext.callAs(a.tenantId(), a.userId(), () -> discounts.of(a.tenantId(), customer));
        assertThat(own.orElseThrow().discountPct()).isEqualByComparingTo("12.5");
        assertThat(own.orElseThrow().cashDiscountPct()).isEqualByComparingTo("2");
        assertThat(own.orElseThrow().maxDiscountPct()).isEqualByComparingTo("6");

        // Another business can neither change nor copy it; a billing operator cannot change it.
        call(put(url).header("If-Match", "\"2\""), b.bearer(), "{\"discountPct\":\"1\"}").andExpect(status().isNotFound());
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> discounts.of(b.tenantId(), customer))).isEmpty();
        call(put(url).header("If-Match", "\"2\""), staffBearer(a, "BILLING_OPERATOR"), "{\"discountPct\":\"1\"}")
                .andExpect(status().isForbidden());

        // Blank clears: the group's discount applies again.
        call(put(url).header("If-Match", "\"2\""), a.bearer(), "{\"discountPct\":\"\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.discountPct").doesNotExist());
    }

    private static String path(UUID party, String tail) {
        return PARTY.replace("{id}", party.toString()) + "/" + tail;
    }

    private UUID party(SignedUp who, String type, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    PartyDiscounts discounts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
