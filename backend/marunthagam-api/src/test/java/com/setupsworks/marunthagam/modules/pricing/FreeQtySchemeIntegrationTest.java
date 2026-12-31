package com.setupsworks.marunthagam.modules.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Free-quantity schemes (PRC-04) on PostgreSQL 17: add, list with filters, change with If-Match, switch off and on,
 * the overlap rule in the service and in the database trigger, the table constraints, audit, permissions and another
 * tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class FreeQtySchemeIntegrationTest {

    private static final String BASE = "/api/v1/free-qty-schemes";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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
    void addListChangeSwitchOffAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "fqsadd", "items-terms");
        UUID para = item(owner, "Paracetamol 500", "PCM500", true);
        UUID amox = item(owner, "Amoxicillin 250", null, true);

        String created = call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "SALE", "10", "1",
                TODAY, null, " Diwali offer ")), owner)
                .andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.itemCode").value("PCM500"))
                .andExpect(jsonPath("$.appliesTo").value("SALE"))
                .andExpect(jsonPath("$.buyQty").value("10.000"))
                .andExpect(jsonPath("$.freeQty").value("1.000"))
                .andExpect(jsonPath("$.validFrom").value(TODAY.toString()))
                .andExpect(jsonPath("$.validTo").doesNotExist())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.state").value("CURRENT"))
                .andExpect(jsonPath("$.notes").value("Diwali offer"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        // A half scheme for purchases, starting next month, and an ended one on another medicine.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "PURCHASE", "10", "0.5",
                TODAY.plusDays(30), null, null)), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("UPCOMING")).andExpect(jsonPath("$.freeQty").value("0.500"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(amox, "BOTH", "20", "3",
                TODAY.minusDays(60), TODAY.minusDays(1), null)), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("ENDED"));

        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                // Same medicine: the newest start first.
                .andExpect(jsonPath("$.items[1].appliesTo").value("PURCHASE"))
                .andExpect(jsonPath("$.items[2].appliesTo").value("SALE"));
        call(get(BASE + "?use=SALE"), owner).andExpect(jsonPath("$.totalItems").value(2)); // SALE + BOTH
        call(get(BASE + "?use=PURCHASE"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?use=BOTH"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?state=CURRENT"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?state=UPCOMING"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?state=ENDED"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=pcm"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_SEARCH_TOO_SHORT"));
        call(get(BASE + "?size=1&page=2"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(BASE + "?page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?state=BOGUS"), owner).andExpect(status().isBadRequest());

        // Change: needs If-Match; the same values keep the version; a real change moves it.
        String change = update("SALE", "12", "2", TODAY, TODAY.plusDays(90), true, "Diwali offer");
        call(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON).content(change), owner)
                .andExpect(status().isPreconditionRequired());
        call(put(BASE + "/" + id).header("If-Match", "\"7\"").contentType(MediaType.APPLICATION_JSON).content(change),
                owner).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "10", "1", TODAY, null, true, "Diwali offer")), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(change),
                owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.buyQty").value("12.000")).andExpect(jsonPath("$.validTo")
                        .value(TODAY.plusDays(90).toString()));
        // Switch off.
        call(put(BASE + "/" + id).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "12", "2", TODAY, TODAY.plusDays(90), false, "Diwali offer")), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("OFF"));
        call(get(BASE + "?state=OFF"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/" + id), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.active").value(false));

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from audit_log where entity_type = 'FREE_QTY_SCHEME' "
                    + "and entity_id = ?", Integer.class, id)).isEqualTo(3); // created, changed, switched off
            return null;
        });
    }

    @Test
    void fieldRulesAreCheckedAtTheApi() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "fqsrules", "items-terms");
        UUID para = item(owner, "Paracetamol 500", null, true);
        UUID closed = item(owner, "Closed Syrup", null, false);

        for (String qty : new String[] { "0", "100000", "1.2345", "-1", "abc", "" }) {
            call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "SALE", qty, "1", TODAY, null,
                    null)), owner).andExpect(status().isBadRequest());
            call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "SALE", "10", qty, TODAY, null,
                    null)), owner).andExpect(status().isBadRequest());
        }
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "SALE", "10", "1", TODAY,
                TODAY.minusDays(1), null)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRICING_DATES_INVALID"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "GIFT", "10", "1", TODAY, null,
                null)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "SALE", "10", "1", TODAY, null,
                "x".repeat(201))), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(UUID.randomUUID(), "SALE", "10", "1",
                TODAY, null, null)), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRICING_ITEM_NOT_FOUND"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(closed, "SALE", "10", "1", TODAY, null,
                null)), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PRICING_ITEM_INACTIVE"));
        call(put(BASE + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "10", "1", TODAY, null, true, null)), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRICING_SCHEME_NOT_FOUND"));
    }

    @Test
    void activeSchemesOfOneMedicineMayNotOverlap() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "fqsoverlap", "items-terms");
        UUID para = item(owner, "Paracetamol 500", null, true);
        String first = create(owner, body(para, "SALE", "10", "1", TODAY, TODAY.plusDays(30), null));

        // Same use, dates touching on the last day: refused. BOTH clashes with SALE.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "SALE", "20", "3",
                TODAY.plusDays(30), null, null)), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICING_SCHEME_OVERLAP"))
                .andExpect(jsonPath("$.otherSchemeId").value(first));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "BOTH", "20", "3", TODAY, null,
                null)), owner).andExpect(status().isConflict());
        // Another use, or the day after it ends: fine.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(para, "PURCHASE", "20", "3", TODAY, null,
                null)), owner).andExpect(status().isCreated());
        String later = create(owner, body(para, "SALE", "20", "3", TODAY.plusDays(31), null, null));
        // Stretching the first one into the later one is refused; switching the first off, then re-adding, works.
        call(put(BASE + "/" + first).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "10", "1", TODAY, null, true, null)), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.otherSchemeId").value(later));
        call(put(BASE + "/" + first).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "10", "1", TODAY, TODAY.plusDays(30), false, null)), owner)
                .andExpect(status().isOk());
        // Switching it back on while still clear of the later one works too.
        call(put(BASE + "/" + first).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "10", "1", TODAY, TODAY.plusDays(30), true, null)), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CURRENT"));

        // The database refuses an overlap on its own (two saves at once can't both pass the service check).
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThatThrownBy(() -> rawInsert(owner, para, "SALE", "5", TODAY.plusDays(5), true))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("overlaps");
            rawInsert(owner, para, "SALE", "5", TODAY.plusDays(5), false); // a switched-off one may overlap
            assertThatThrownBy(() -> jdbc.update("update free_qty_scheme set buy_qty = 0 where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update free_qty_scheme set applies_to = 'GIFT' where id = ?::uuid",
                    first)).isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update free_qty_scheme set valid_to = valid_from - 1 where id = "
                    + "?::uuid", first)).isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> jdbc.update("update free_qty_scheme set notes = '  ' where id = ?::uuid", first))
                    .isInstanceOf(DataAccessException.class);
            return null;
        });
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "fqsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "fqsb", "items-terms");
        UUID paraA = item(a, "Paracetamol 500", null, true);
        UUID paraB = item(b, "Paracetamol 500", null, true);
        String schemeA = create(a, body(paraA, "SALE", "10", "1", TODAY, null, null));
        create(b, body(paraB, "SALE", "10", "1", TODAY, null, null));

        // Only the owner holds the permissions today (there is no wholesale manager role yet).
        String manager = staffBearer(a, "BRANCH_MANAGER");
        for (MockHttpServletRequestBuilder req : new MockHttpServletRequestBuilder[] { get(BASE),
                get(BASE + "/" + schemeA),
                post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(paraA, "PURCHASE", "10", "1", TODAY,
                        null, null)),
                put(BASE + "/" + schemeA).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                        .content(update("SALE", "10", "1", TODAY, null, false, null)) }) {
            mvc.perform(req.header("Authorization", manager)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());

        // Tenant B sees only its own scheme and gets 404 (never 403) for tenant A's scheme and medicine.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(paraB.toString()));
        call(get(BASE + "/" + schemeA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRICING_SCHEME_NOT_FOUND"));
        call(put(BASE + "/" + schemeA).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("SALE", "10", "1", TODAY, null, false, null)), b).andExpect(status().isNotFound());
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(paraA, "PURCHASE", "10", "1", TODAY, null,
                null)), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRICING_ITEM_NOT_FOUND"));
        // A's scheme is untouched.
        call(get(BASE + "/" + schemeA), a).andExpect(jsonPath("$.active").value(true));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private String create(SignedUp who, String body) throws Exception {
        String res = call(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private static String body(UUID itemId, String use, String buy, String free, LocalDate from, LocalDate to,
            String notes) {
        return "{\"itemId\":\"%s\",\"appliesTo\":\"%s\",\"buyQty\":\"%s\",\"freeQty\":\"%s\",\"validFrom\":\"%s\"%s%s}"
                .formatted(itemId, use, buy, free, from, to == null ? "" : ",\"validTo\":\"" + to + "\"",
                        notes == null ? "" : ",\"notes\":\"" + notes + "\"");
    }

    private static String update(String use, String buy, String free, LocalDate from, LocalDate to, boolean active,
            String notes) {
        return "{\"appliesTo\":\"%s\",\"buyQty\":\"%s\",\"freeQty\":\"%s\",\"validFrom\":\"%s\",\"active\":%s%s%s}"
                .formatted(use, buy, free, from, active, to == null ? "" : ",\"validTo\":\"" + to + "\"",
                        notes == null ? "" : ",\"notes\":\"" + notes + "\"");
    }

    private UUID item(SignedUp who, String name, String code, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), code, name, active));
        return id;
    }

    private void rawInsert(SignedUp who, UUID itemId, String use, String buy, LocalDate from, boolean active) {
        jdbc.update("""
                insert into free_qty_scheme (id, tenant_id, item_id, applies_to, buy_qty, free_qty, valid_from, active,
                                             created_at, updated_at)
                values (?, ?, ?, ?, ?::numeric, 1, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), itemId, use,
                buy, from, active);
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
