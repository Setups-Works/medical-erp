package com.setupsworks.marunthagam.modules.taxation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * GST configuration (/gst/settings, GST-09) on PostgreSQL 17: the registrations list, the tax rate master and the HSN to
 * rate mapping. Rates in these tests are arbitrary placeholder numbers, not statutory values (nothing is seeded).
 * Covers CRUD, filters and paging, If-Match, immutability, overlap / duplicate / period rules, HSN and percentage
 * boundaries, audit, permission, cross-tenant isolation and the database constraints. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class GstConfigurationIntegrationTest {

    private static final String RATES = "/api/v1/tax-rates";
    private static final String HSN = "/api/v1/hsn-rates";
    private static final String REGISTRATIONS = "/api/v1/gst/registrations";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    Clock clock;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void presetsAreTheSameForEveryTenantAndAddNothing() throws Exception {
        SignedUp one = CrossTenantSupport.signUp(mvc, "presetone", "items-terms");
        SignedUp two = CrossTenantSupport.signUp(mvc, "presettwo", "items-terms");
        for (SignedUp who : new SignedUp[] { one, two }) {
            call(get(RATES + "/presets"), who).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3))
                    .andExpect(jsonPath("$.items[0].code").value("MEDICINE"))
                    .andExpect(jsonPath("$.items[0].rate").value("5.00"));
            call(get(RATES), who).andExpect(jsonPath("$.totalItems").value(0));
        }
    }

    @Test
    void hsnGstLookup() throws Exception {
        SignedUp one = CrossTenantSupport.signUp(mvc, "lookupone", "items-terms");
        SignedUp two = CrossTenantSupport.signUp(mvc, "lookuptwo", "items-terms");

        // An 8 digit code falls back to its heading; CGST and SGST are half each.
        call(get(HSN + "/lookup?hsn=30049099"), one).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(2))
                .andExpect(jsonPath("$.suggestions[0].hsn").value("3004"))
                .andExpect(jsonPath("$.suggestions[0].rate").value("5.00"))
                .andExpect(jsonPath("$.suggestions[0].cgst").value("2.50"))
                .andExpect(jsonPath("$.suggestions[1].rate").value("0.00"))
                .andExpect(jsonPath("$.yourRate").doesNotExist());
        // The longest listed code wins over its heading.
        call(get(HSN + "/lookup?hsn=33061010"), one).andExpect(jsonPath("$.suggestions.length()").value(1))
                .andExpect(jsonPath("$.suggestions[0].hsn").value("33061010"));
        call(get(HSN + "/lookup?hsn=8415"), one).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(0));
        call(get(HSN + "/lookup?hsn=30"), one).andExpect(status().isBadRequest());

        // Cross-tenant: one business's saved rate is never shown to another.
        String res = postRate(one, rate("7.5", null, "2026-01-01", null)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        call(post(HSN).contentType(MediaType.APPLICATION_JSON).content("{\"hsn\":\"3004\",\"taxRateId\":\""
                + JsonPath.<String>read(res, "$.id") + "\",\"validFrom\":\"2026-01-01\"}"), one)
                .andExpect(status().isCreated());
        call(get(HSN + "/lookup?hsn=3004"), one).andExpect(jsonPath("$.yourRate").value("7.50"));
        call(get(HSN + "/lookup?hsn=3004"), two).andExpect(jsonPath("$.yourRate").doesNotExist());
    }

    @Test
    void taxRateRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "taxowner", "items-terms");

        // Starts empty: nothing is seeded.
        call(get(RATES), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalPages").value(0));
        call(get(HSN), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        // Create: strings with 2 decimals, cess defaults to 0, ETag = version 0, inUse 0.
        String res = postRate(owner, rate("7.5", null, "2026-01-01", null)).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.rate").value("7.50"))
                .andExpect(jsonPath("$.cess").value("0.00")).andExpect(jsonPath("$.validFrom").value("2026-01-01"))
                .andExpect(jsonPath("$.validTo").doesNotExist()).andExpect(jsonPath("$.inUse").value(0))
                .andExpect(jsonPath("$.version").value(0)).andReturn().getResponse().getContentAsString();
        UUID first = UUID.fromString(JsonPath.read(res, "$.id"));

        // Percentage boundaries: 0 and 100 are fine; 100.01, 3 decimals, negative and text are field errors.
        postRate(owner, rate("0", "0", "2026-01-01", null)).andExpect(status().isCreated());
        postRate(owner, rate("100", "100.00", "2026-01-01", null)).andExpect(status().isCreated());
        for (String bad : new String[] { "100.01", "7.555", "-1", "abc", "", "1e1" }) {
            postRate(owner, rate(bad, null, "2026-02-01", null)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("rate"))
                    .andExpect(jsonPath("$.errors[0].message").value("Enter a percentage from 0 to 100 with up to 2 decimals."));
        }
        postRate(owner, rate("7.5", "100.01", "2026-02-01", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("cess"));

        // All field errors at once.
        postRate(owner, "{\"rate\":\"x\",\"cess\":\"y\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[?(@.field == 'validFrom')].code").value("NOT_NULL"));

        // Same rate + cess + start date: duplicate. Overlap with the open-ended row: overlap.
        postRate(owner, rate("7.50", "0.00", "2026-01-01", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_DUPLICATE"));
        postRate(owner, rate("7.5", null, "2026-06-01", "2026-07-01")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_OVERLAP"));
        // A different cess is a different rate: no overlap with the first.
        postRate(owner, rate("7.5", "1.25", "2026-01-01", null)).andExpect(status().isCreated());
        // End date before start.
        postRate(owner, rate("9", null, "2026-06-01", "2026-05-31")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_PERIOD_INVALID")).andExpect(jsonPath("$.field").value("validTo"));
        // A one-day row is fine.
        postRate(owner, rate("9", null, "2026-06-01", "2026-06-01")).andExpect(status().isCreated());

        // End-date the first rate; a new row of the same rate can start the day after, not on the last day.
        putRate(owner, first, 0, "{\"validTo\":\"2026-06-30\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.validTo").value("2026-06-30"))
                .andExpect(jsonPath("$.rate").value("7.50")).andExpect(jsonPath("$.validFrom").value("2026-01-01"));
        postRate(owner, rate("7.5", null, "2026-06-30", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_OVERLAP"));
        String second = postRate(owner, rate("7.5", null, "2026-07-01", null)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID secondId = UUID.fromString(JsonPath.read(second, "$.id"));
        // Can't stretch the first rate over the second, nor end it before it started, nor send no date.
        putRate(owner, first, 1, "{\"validTo\":\"2026-07-01\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_OVERLAP"));
        putRate(owner, first, 1, "{\"validTo\":\"2025-12-31\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_PERIOD_INVALID"));
        putRate(owner, first, 1, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("validTo"));
        putRate(owner, first, 1, "{\"validTo\":\"not-a-date\"}").andExpect(status().isBadRequest());

        // If-Match: stale 409, missing 428, unchanged keeps the version and writes no audit entry.
        long auditBefore = count(owner, "select count(*) from audit_log where entity_type = 'TAX_RATE'");
        putRate(owner, first, 1, "{\"validTo\":\"2026-06-30\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'TAX_RATE'")).isEqualTo(auditBefore);
        putRate(owner, first, 0, "{\"validTo\":\"2026-06-29\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(RATES + "/" + first).contentType(MediaType.APPLICATION_JSON).content("{\"validTo\":\"2026-06-29\"}"), owner)
                .andExpect(status().isPreconditionRequired());
        call(put(RATES + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"validTo\":\"2026-06-29\"}"), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));

        // The rate, cess and start can't be edited: the body has no such fields, and the database refuses it too.
        assertDbRejects(owner, "update tax_rate set rate = 8 where id = ?", first);
        assertDbRejects(owner, "update tax_rate set cess = 1 where id = ?", first);
        assertDbRejects(owner, "update tax_rate set valid_from = date '2026-02-01' where id = ?", first);

        // List: newest first, paging, size limit. 6 rows were saved.
        call(get(RATES), owner).andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[0].validFrom").value("2026-07-01"))
                .andExpect(jsonPath("$.items[0].id").value(secondId.toString()));
        int active = JsonPath.<Integer>read(call(get(RATES + "?active=true"), owner).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.totalItems");
        int inactive = JsonPath.<Integer>read(call(get(RATES + "?active=false"), owner).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.totalItems");
        assertThat(active + inactive).isEqualTo(6); // every row is on exactly one side of "today"
        call(get(RATES + "?size=4&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(RATES + "?size=500"), owner).andExpect(status().isBadRequest());
        call(get(RATES + "?page=-1"), owner).andExpect(status().isBadRequest());

        // Audit: create has the values, the update has only the end date before / after.
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'TAX_RATE' and action = 'UPDATE' "
                        + "and entity_id = ? order by at limit 1", String.class, first.toString()));
        assertThat(after).contains("\"validTo\": \"2026-06-30\"").doesNotContain("rate");
        String before = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select before::text from audit_log where entity_type = 'TAX_RATE' and action = 'UPDATE' "
                        + "and entity_id = ? order by at limit 1", String.class, first.toString()));
        assertThat(before).contains("validTo").doesNotContain("rate");
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'TAX_RATE' and action = 'CREATE'"))
                .isEqualTo(6);

        // The database keeps the shape too.
        assertDbRejects(owner, "update tax_rate set valid_to = date '2025-01-01' where id = ?", secondId);
        assertInsertRejected(owner, "100.01", "0", "2030-01-01", null);
        assertInsertRejected(owner, "5.005", "0", "2030-01-01", null);
        assertInsertRejected(owner, "5", "-1", "2030-01-01", null);
        assertInsertRejected(owner, "5", "100.5", "2030-01-01", null);
        assertInsertRejected(owner, "5", "0", "2030-01-01", "2029-01-01");
        assertInsertRejected(owner, "7.5", "0", "2026-01-01", null); // unique (tenant, rate, cess, start)
    }

    @Test
    void activeFilterUsesToday() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "taxactive", "items-terms");
        LocalDate today = LocalDate.now(clock); // the same clock the service uses
        createRate(owner, rate("1", null, today.minusYears(2).toString(), today.minusYears(1).toString())); // ended
        createRate(owner, rate("2", null, today.minusYears(1).toString(), null)); // running
        createRate(owner, rate("3", null, today.toString(), today.toString())); // starts and ends today: running
        createRate(owner, rate("4", null, today.plusDays(10).toString(), null)); // not started
        call(get(RATES + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(RATES + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(RATES), owner).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.items[0].rate").value("4.00"));
    }

    @Test
    void hsnRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "hsnowner", "items-terms");
        UUID rateA = createRate(owner, rate("7.5", null, "2026-01-01", "2026-12-31"));
        UUID rateB = createRate(owner, rate("9", "1", "2027-01-01", null));

        // Create: 4, 6 and 8 digits; the item shows the rate and cess of its tax rate.
        String res = postHsn(owner, hsn("3004", rateA, "2026-02-01", null)).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.hsn").value("3004"))
                .andExpect(jsonPath("$.rate").value("7.50")).andExpect(jsonPath("$.cess").value("0.00"))
                .andExpect(jsonPath("$.taxRateId").value(rateA.toString())).andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        UUID h3004 = UUID.fromString(JsonPath.read(res, "$.id"));
        postHsn(owner, hsn("300490", rateA, "2026-02-01", null)).andExpect(status().isCreated());
        postHsn(owner, hsn(" 30049099 ", rateA, "2026-02-01", null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.hsn").value("30049099"));
        postHsn(owner, hsn("9018", rateB, "2027-01-01", null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.cess").value("1.00"));

        // The rate shows how many HSN rows use it.
        call(get(RATES), owner).andExpect(jsonPath("$.items[?(@.id == '" + rateA + "')].inUse").value(3))
                .andExpect(jsonPath("$.items[?(@.id == '" + rateB + "')].inUse").value(1));

        // HSN pattern: 4, 6, 8 digits only.
        for (String bad : new String[] { "300", "30049", "3004909", "300490999", "30A4", "3004.9", "" }) {
            postHsn(owner, hsn(bad, rateA, "2026-03-01", null)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("hsn"))
                    .andExpect(jsonPath("$.errors[0].message").value("Enter a 4, 6 or 8 digit HSN code."));
        }
        postHsn(owner, "{\"hsn\":\"3004\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));

        // One HSN, one rate on any day: same start and overlapping periods are refused.
        postHsn(owner, hsn("3004", rateA, "2026-02-01", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_HSN_OVERLAP"));
        postHsn(owner, hsn("3004", rateA, "2026-05-01", "2026-05-31")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_HSN_OVERLAP"));
        // End the 3004 mapping on 2026-12-31; the next one (other rate) can start 2027-01-01, not a day earlier.
        putHsn(owner, h3004, 0, "{\"validTo\":\"2026-12-31\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.validTo").value("2026-12-31"));
        postHsn(owner, hsn("3004", rateB, "2026-12-31", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_PERIOD_MISMATCH")); // rate B starts 2027-01-01
        postHsn(owner, hsn("3004", rateB, "2027-01-01", null)).andExpect(status().isCreated());
        // The mapping's start must be inside the rate's period: before it, after its end; its last day is fine.
        postHsn(owner, hsn("1234", rateA, "2025-12-31", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_PERIOD_MISMATCH")).andExpect(jsonPath("$.field").value("validFrom"));
        postHsn(owner, hsn("1234", rateA, "2027-01-01", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_PERIOD_MISMATCH"));
        postHsn(owner, hsn("1234", rateA, "2026-12-31", null)).andExpect(status().isCreated());
        postHsn(owner, hsn("5678", rateA, "2026-06-01", "2026-05-31")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_PERIOD_INVALID"));
        postHsn(owner, hsn("5678", UUID.randomUUID(), "2026-06-01", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND")).andExpect(jsonPath("$.field").value("taxRateId"));

        // Stretching an end date can't create an overlap; ending before the start is refused.
        putHsn(owner, h3004, 1, "{\"validTo\":\"2027-01-01\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_HSN_OVERLAP"));
        putHsn(owner, h3004, 1, "{\"validTo\":\"2026-01-31\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_PERIOD_INVALID"));
    }

    @Test
    void hsnListFiltersIfMatchAndConstraints() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "hsnlist", "items-terms");
        UUID rateA = createRate(owner, rate("7.5", null, "2020-01-01", null));
        UUID rateB = createRate(owner, rate("9", null, "2020-01-01", "2020-12-31"));
        UUID ended = createHsn(owner, hsn("3004", rateA, "2020-01-01", null));
        createHsn(owner, hsn("300490", rateA, "2020-01-01", null));
        createHsn(owner, hsn("300412", rateA, "2020-01-01", null));
        createHsn(owner, hsn("9018", rateB, "2020-01-01", "2020-12-31"));
        createHsn(owner, hsn("4004", rateA, "2020-01-01", null));

        call(get(HSN), owner).andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.items[0].hsn").value("3004"));
        // q: contains, starts-with first; at least 2 digits, digits only.
        call(get(HSN + "?q=3004"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].hsn").value("3004")).andExpect(jsonPath("$.items[1].hsn").value("300412"));
        call(get(HSN + "?q=4004"), owner).andExpect(jsonPath("$.totalItems").value(1)); // contains, not only prefix
        call(get(HSN + "?q=0049"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(HSN + "?q=04"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(HSN + "?q=30"), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(HSN + "?q=3"), owner).andExpect(status().isBadRequest());
        call(get(HSN + "?q=ab"), owner).andExpect(status().isBadRequest());
        call(get(HSN + "?taxRateId=" + rateB), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].hsn").value("9018"));
        call(get(HSN + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(HSN + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(HSN + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(HSN + "?size=500"), owner).andExpect(status().isBadRequest());

        // If-Match, unchanged save and audit.
        long auditBefore = count(owner, "select count(*) from audit_log where entity_type = 'HSN_TAX'");
        putHsn(owner, ended, 0, "{\"validTo\":\"2021-06-30\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        putHsn(owner, ended, 1, "{\"validTo\":\"2021-06-30\"}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'HSN_TAX'")).isEqualTo(auditBefore + 1);
        putHsn(owner, ended, 0, "{\"validTo\":\"2021-07-01\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(HSN + "/" + ended).contentType(MediaType.APPLICATION_JSON).content("{\"validTo\":\"2021-07-01\"}"), owner)
                .andExpect(status().isPreconditionRequired());
        call(put(HSN + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"validTo\":\"2021-07-01\"}"), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TAX_HSN_RATE_NOT_FOUND"));
        putHsn(owner, ended, 1, "{}").andExpect(status().isBadRequest());
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'HSN_TAX' and action = 'CREATE'"))
                .isEqualTo(5);
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'HSN_TAX' and action = 'CREATE' "
                        + "and summary like 'Set HSN 9018%'", String.class))).contains("\"hsn\": \"9018\"")
                .contains("\"rate\": \"9.00\"");

        // The database holds the shape: HSN digits, one start per HSN, immutable HSN / rate / start.
        assertDbRejects(owner, "update hsn_tax set hsn = '3005' where id = ?", ended);
        assertDbRejects(owner, "update hsn_tax set valid_from = date '2019-01-01' where id = ?", ended);
        assertDbRejects(owner, "update hsn_tax set tax_rate_id = '" + rateB + "' where id = ?", ended);
        assertDbRejects(owner, "update hsn_tax set valid_to = date '2019-01-01' where id = ?", ended);
        for (String badHsn : new String[] { "300", "30049", "3004A", "300490999" }) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                    insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, updated_at)
                    values (?, ?, ?, ?, date '2021-01-01', now(), now())""", Uuids.v7(), owner.tenantId(), badHsn, rateA)))
                    .as(badHsn).isInstanceOf(Exception.class);
        }
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, updated_at)
                values (?, ?, '3004', ?, date '2020-01-01', now(), now())""", Uuids.v7(), owner.tenantId(), rateA)))
                .isInstanceOf(Exception.class); // unique (tenant, hsn, start)
    }

    @Test
    void rateEndDateCannotPrecedeItsHsnRows() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rateend", "items-terms");
        UUID rate = createRate(owner, rate("7.5", null, "2026-01-01", null));
        createHsn(owner, hsn("3004", rate, "2026-06-01", null));
        putRate(owner, rate, 0, "{\"validTo\":\"2026-05-31\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAX_RATE_PERIOD_MISMATCH")).andExpect(jsonPath("$.field").value("validTo"));
        putRate(owner, rate, 0, "{\"validTo\":\"2026-06-01\"}").andExpect(status().isOk());
    }

    @Test
    void registrationsAreTheTenantsOwnCompaniesReadOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "gsta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "gstb", "items-terms");
        call(get(REGISTRATIONS), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));

        // The primary company is listed first even though it was added last.
        UUID second = company(a, "Alpha Wholesale", null, "COMPOSITION", "27BBBBB1111B1ZN", "BBBBB1111B", "27", false, 1);
        company(a, "Alpha Retail Unregistered", null, "UNREGISTERED", null, "CCCCC2222C", "33", false, 2);
        UUID primary = company(a, "Alpha Medicals", "Alpha Pharma", "REGULAR", "33AAAAA0000A1Z9", "AAAAA0000A", "33", true, 3);
        company(b, "Beta Secret Medicals", null, "REGULAR", "33DDDDD3333D1Z0", "DDDDD3333D", "33", true, 0);

        String json = call(get(REGISTRATIONS), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value(primary.toString()))
                .andExpect(jsonPath("$.items[0].legalName").value("Alpha Medicals"))
                .andExpect(jsonPath("$.items[0].tradeName").value("Alpha Pharma"))
                .andExpect(jsonPath("$.items[0].gstin").value("33AAAAA0000A1Z9"))
                .andExpect(jsonPath("$.items[0].registrationType").value("REGULAR"))
                .andExpect(jsonPath("$.items[0].registrationTypeLabel").value("Regular"))
                .andExpect(jsonPath("$.items[0].stateCode").value("33"))
                .andExpect(jsonPath("$.items[0].stateName").value("Tamil Nadu"))
                .andExpect(jsonPath("$.items[0].pan").value("AAAAA0000A"))
                .andExpect(jsonPath("$.items[0].primary").value(true))
                .andExpect(jsonPath("$.items[1].id").value(second.toString()))
                .andExpect(jsonPath("$.items[1].registrationType").value("COMPOSITION"))
                .andExpect(jsonPath("$.items[1].registrationTypeLabel").value("Composition"))
                .andExpect(jsonPath("$.items[1].primary").value(false))
                .andExpect(jsonPath("$.items[2].gstin").doesNotExist())
                .andExpect(jsonPath("$.items[2].registrationTypeLabel").value("Not registered"))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("Beta Secret");
        call(get(REGISTRATIONS), b).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].legalName").value("Beta Secret Medicals"));

        // Read-only: nothing to write here.
        call(post(REGISTRATIONS).contentType(MediaType.APPLICATION_JSON).content("{}"), a)
                .andExpect(status().is4xxClientError());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "taxa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "taxb", "items-terms");
        UUID rateA = createRate(a, rate("7.5", null, "2026-01-01", null));
        UUID hsnA = createHsn(a, hsn("3004", rateA, "2026-01-01", null));
        UUID rateB = createRate(b, rate("7.5", null, "2026-01-01", null));

        // Tenant B sees none of A's rows, can't end-date them (404), can't map to A's rate (400), and A's data is intact.
        call(get(RATES), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(rateB.toString()));
        call(get(RATES + "?active=true"), b).andExpect(jsonPath("$.items[?(@.id == '" + rateA + "')]").isEmpty());
        call(get(HSN), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(HSN + "?taxRateId=" + rateA), b).andExpect(jsonPath("$.totalItems").value(0));
        putRate(b, rateA, 0, "{\"validTo\":\"2026-02-01\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));
        putHsn(b, hsnA, 0, "{\"validTo\":\"2026-02-01\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_HSN_RATE_NOT_FOUND"));
        postHsn(b, hsn("3004", rateA, "2026-01-01", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_RATE_NOT_FOUND"));
        // B may use the same HSN and the same rate values for itself.
        postHsn(b, hsn("3004", rateB, "2026-01-01", null)).andExpect(status().isCreated());
        call(get(HSN), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(RATES), a).andExpect(jsonPath("$.items[0].validTo").doesNotExist()).andExpect(jsonPath("$.items[0].version").value(0));
        // The database refuses a mapping that points at another tenant's rate (composite foreign key).
        assertThatThrownBy(() -> TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.update("""
                insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, updated_at)
                values (?, ?, '9999', ?, date '2026-01-01', now(), now())""", Uuids.v7(), b.tenantId(), rateA)))
                .isInstanceOf(Exception.class);

        // Only OWNER and ACCOUNTANT hold taxation.settings.manage; other roles get 403 on every endpoint.
        String body = rate("8.5", null, "2027-01-01", null);
        String endBody = "{\"validTo\":\"2026-02-01\"}";
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String who = staffBearer(a, role);
            mvc.perform(get(REGISTRATIONS).header("Authorization", who)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(RATES).header("Authorization", who)).andExpect(status().isForbidden());
            mvc.perform(post(RATES).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
            mvc.perform(put(RATES + "/" + rateA).header("Authorization", who).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content(endBody)).andExpect(status().isForbidden());
            mvc.perform(get(HSN).header("Authorization", who)).andExpect(status().isForbidden());
            mvc.perform(post(HSN).header("Authorization", who).contentType(MediaType.APPLICATION_JSON)
                    .content(hsn("3005", rateA, "2026-01-01", null))).andExpect(status().isForbidden());
            mvc.perform(put(HSN + "/" + hsnA).header("Authorization", who).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content(endBody)).andExpect(status().isForbidden());
        }
        mvc.perform(get(RATES)).andExpect(status().isUnauthorized());
        mvc.perform(get(HSN)).andExpect(status().isUnauthorized());
        mvc.perform(get(REGISTRATIONS)).andExpect(status().isUnauthorized());

        // The accountant can do the whole page.
        String accountant = staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(REGISTRATIONS).header("Authorization", accountant)).andExpect(status().isOk());
        mvc.perform(get(RATES).header("Authorization", accountant)).andExpect(status().isOk());
        mvc.perform(post(RATES).header("Authorization", accountant).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(put(HSN + "/" + hsnA).header("Authorization", accountant).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"validTo\":\"2026-12-31\"}")).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- helpers

    private static String rate(String rate, String cess, String from, String to) {
        return "{\"rate\":\"%s\"%s,\"validFrom\":\"%s\"%s}".formatted(rate, cess == null ? "" : ",\"cess\":\"" + cess + "\"",
                from, to == null ? "" : ",\"validTo\":\"" + to + "\"");
    }

    private static String hsn(String hsn, UUID rate, String from, String to) {
        return "{\"hsn\":\"%s\",\"taxRateId\":\"%s\",\"validFrom\":\"%s\"%s}".formatted(hsn, rate, from,
                to == null ? "" : ",\"validTo\":\"" + to + "\"");
    }

    private UUID createRate(SignedUp who, String json) throws Exception {
        return UUID.fromString(JsonPath.read(postRate(who, json).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id"));
    }

    private UUID createHsn(SignedUp who, String json) throws Exception {
        return UUID.fromString(JsonPath.read(postHsn(who, json).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postRate(SignedUp who, String json) throws Exception {
        return call(post(RATES).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions postHsn(SignedUp who, String json) throws Exception {
        return call(post(HSN).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putRate(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(RATES + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private ResultActions putHsn(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(HSN + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void assertDbRejects(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(Exception.class);
    }

    private void assertInsertRejected(SignedUp who, String rate, String cess, String from, String to) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into tax_rate (id, tenant_id, rate, cess, valid_from, valid_to, created_at, updated_at)
                values (?, ?, cast(? as numeric), cast(? as numeric), cast(? as date), cast(? as date), now(), now())""",
                Uuids.v7(), who.tenantId(), rate, cess, from, to))).as(rate + "/" + cess + "/" + from + "/" + to)
                .isInstanceOf(Exception.class);
    }

    /** A company straight into the table (the onboarding API is not the point here); {@code order} sets created_at. */
    private UUID company(SignedUp who, String legal, String trade, String type, String gstin, String pan, String state,
            boolean primary, int order) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into company (id, tenant_id, is_primary, registration_type, gstin, legal_name, trade_name, pan,
                                     address_line1, pin, city, state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', ?,
                        now() + make_interval(secs => ?), now())""", id, who.tenantId(), primary, type, gstin, legal, trade,
                pan, state, (double) order));
        return id;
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
