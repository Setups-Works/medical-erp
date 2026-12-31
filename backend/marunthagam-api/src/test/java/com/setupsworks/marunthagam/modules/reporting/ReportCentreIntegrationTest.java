package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The Reports centre (RPT-13) on PostgreSQL 17: the catalogue follows permissions, favourites, recent reports and
 * saved filters are personal, filter rules, and nothing leaks between people or businesses.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ReportCentreIntegrationTest {

    private static final String URL = "/api/v1/report-centre";

    @Test
    void ownerSeesTheCatalogueAndKeepsFavouritesAndRecent() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rcowner", "items-terms");
        String auth = owner.bearer();
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reports.length()").value(6))
                .andExpect(jsonPath("$.reports[0].code").value("PURCHASE_HISTORY"))
                .andExpect(jsonPath("$.reports[0].route").value("/reports/purchase"))
                .andExpect(jsonPath("$.reports[0].supportsDateRange").value(true))
                .andExpect(jsonPath("$.reports[0].favourite").value(false))
                .andExpect(jsonPath("$.recent.length()").value(0)).andExpect(jsonPath("$.filters.length()").value(0))
                .andExpect(jsonPath("$.nameMax").value(60));

        // Favourite twice is fine; unfavourite twice too.
        send(put(URL + "/favourites/STOCK"), auth).andExpect(status().isNoContent());
        send(put(URL + "/favourites/STOCK"), auth).andExpect(status().isNoContent());
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(jsonPath("$.reports[2].code").value("STOCK"))
                .andExpect(jsonPath("$.reports[2].favourite").value(true))
                .andExpect(jsonPath("$.reports[0].favourite").value(false));
        send(delete(URL + "/favourites/STOCK"), auth).andExpect(status().isNoContent());
        send(delete(URL + "/favourites/STOCK"), auth).andExpect(status().isNoContent());
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(jsonPath("$.reports[2].favourite").value(false));
        send(put(URL + "/favourites/NOPE"), auth).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPORTING_REPORT_UNKNOWN"));

        // Recent: newest first, one row per report, at most 8 (there are 5 reports).
        for (String code : new String[] { "STOCK", "EXPIRY", "AUDIT", "STOCK" }) {
            send(post(URL + "/recent/" + code), auth).andExpect(status().isNoContent());
        }
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(jsonPath("$.recent.length()").value(3))
                .andExpect(jsonPath("$.recent[0].code").value("STOCK"))
                .andExpect(jsonPath("$.recent[1].code").value("AUDIT"))
                .andExpect(jsonPath("$.recent[2].code").value("EXPIRY"));
        send(post(URL + "/recent/NOPE"), auth).andExpect(status().isNotFound());
    }

    @Test
    void savedFiltersAreCheckedAndPersonal() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rcfilter", "items-terms");
        String auth = owner.bearer();
        String ok = "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\" This quarter \",\"from\":\"2026-10-01\","
                + "\"to\":\"2026-12-31\",\"search\":\"  cipla \"}";
        String id = JsonPath.read(filter(auth, ok).andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("This quarter")).andExpect(jsonPath("$.search").value("cipla"))
                .andExpect(jsonPath("$.from").value("2026-10-01")).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(jsonPath("$.filters.length()").value(1))
                .andExpect(jsonPath("$.filters[0].id").value(id));

        // Same name (any case) for the same report is taken; for another report it is fine.
        filter(auth, ok.replace("This quarter", "THIS QUARTER")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORTING_FILTER_NAME_TAKEN"));
        filter(auth, "{\"reportCode\":\"PURCHASE_SUPPLIERS\",\"name\":\"This quarter\",\"from\":\"2026-10-01\"}")
                .andExpect(status().isCreated());

        // Rules.
        filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"A\",\"search\":\"cipla\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_FILTER_NAME_INVALID"));
        filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"Nothing\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_FILTER_EMPTY"));
        filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"Backwards\",\"from\":\"2026-12-31\","
                + "\"to\":\"2026-10-01\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"Short search\",\"search\":\"c\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_FILTER_SEARCH_INVALID"));
        filter(auth, "{\"reportCode\":\"PURCHASE_SUPPLIERS\",\"name\":\"No search here\",\"search\":\"cipla\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_FILTER_NOT_SUPPORTED"));
        filter(auth, "{\"reportCode\":\"STOCK\",\"name\":\"No dates here\",\"from\":\"2026-10-01\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_FILTER_NOT_SUPPORTED"));
        filter(auth, "{\"reportCode\":\"NOPE\",\"name\":\"Whatever\",\"from\":\"2026-10-01\"}")
                .andExpect(status().isNotFound());
        filter(auth, "{\"name\":\"No report\",\"from\":\"2026-10-01\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"" + "n".repeat(61) + "\",\"from\":\"2026-10-01\"}")
                .andExpect(status().isBadRequest());

        // At most 20 per report.
        for (int i = 0; i < 19; i++) {
            filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"Filter " + i + "\",\"search\":\"cipla\"}")
                    .andExpect(status().isCreated());
        }
        filter(auth, "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"One too many\",\"search\":\"cipla\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORTING_FILTER_LIMIT"));

        send(delete(URL + "/saved-filters/" + id), auth).andExpect(status().isNoContent());
        send(delete(URL + "/saved-filters/" + id), auth).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPORTING_FILTER_NOT_FOUND"));
    }

    @Test
    void catalogueFollowsPermissionsAndNothingLeaksBetweenPeopleOrBusinesses() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rca", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "rcb", "items-terms");
        String save = "{\"reportCode\":\"PURCHASE_HISTORY\",\"name\":\"Mine\",\"search\":\"cipla\"}";
        String filterId = JsonPath.read(filter(a.bearer(), save).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id");
        send(put(URL + "/favourites/AUDIT"), a.bearer()).andExpect(status().isNoContent());
        send(post(URL + "/recent/AUDIT"), a.bearer()).andExpect(status().isNoContent());

        // Another business sees none of it, and cannot delete A's filter.
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.filters.length()").value(0)).andExpect(jsonPath("$.recent.length()").value(0))
                .andExpect(jsonPath("$.reports[4].code").value("AUDIT"))
                .andExpect(jsonPath("$.reports[4].favourite").value(false));
        send(delete(URL + "/saved-filters/" + filterId), b.bearer()).andExpect(status().isNotFound());

        // A colleague in the same business sees none of A's personal items either, only what their role allows.
        String accountant = staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(URL).header("Authorization", accountant)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reports.length()").value(2))
                .andExpect(jsonPath("$.reports[0].code").value("PURCHASE_HISTORY"))
                .andExpect(jsonPath("$.reports[1].code").value("PURCHASE_SUPPLIERS"))
                .andExpect(jsonPath("$.filters.length()").value(0)).andExpect(jsonPath("$.recent.length()").value(0));
        send(delete(URL + "/saved-filters/" + filterId), accountant).andExpect(status().isNotFound());
        // A report they may not open is unknown to every write.
        send(put(URL + "/favourites/AUDIT"), accountant).andExpect(status().isNotFound());
        send(post(URL + "/recent/STOCK"), accountant).andExpect(status().isNotFound());
        filter(accountant, "{\"reportCode\":\"STOCK\",\"name\":\"Nope\",\"search\":\"x1\"}")
                .andExpect(status().isNotFound());

        String cashier = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", cashier)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reports.length()").value(0));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String auth)
            throws Exception {
        return mvc.perform(req.header("Authorization", auth));
    }

    private ResultActions filter(String auth, String json) throws Exception {
        return mvc.perform(post(URL + "/saved-filters").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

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
