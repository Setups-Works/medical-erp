package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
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
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.security.TenantContext;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Customer credit limit page (PTY-07, /wholesale/credit) on PostgreSQL 17: the credit list (figures to 4 places,
 * statuses and their boundaries, filter, search, paging, sort, who is left out), changing limit and days with a
 * reason (If-Match, validation, no-op, audit, history), overrides (grant, one at a time, revoke, expiry on the
 * database clock, the immutability trigger), the credit gate the sales posting calls (an override lets one bill
 * through and is used up with it), cross-tenant 404 on every endpoint and permissions. Documents are inserted directly
 * because nothing posts them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CreditLimitIntegrationTest {

    private static final String BASE = "/api/v1/credit/customers";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    CreditGate gate;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void listFiguresStatusesFilterSearchAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credlist", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "credlistb", "items-terms");
        Books books = books(owner);
        LocalDate today = LocalDate.now(IST);
        UUID alpha = party(owner, "RETAILER", "Alpha Medicals", "1000", 30);
        UUID beta = party(owner, "CUSTOMER", "Beta Customer", "1000", 30);
        UUID gamma = party(owner, "CUSTOMER", "Gamma Customer", "1000", 30);
        UUID delta = party(owner, "CUSTOMER", "Delta Customer", null, 30);
        UUID epsilon = party(owner, "RETAILER", "Epsilon Stores", "1000", 30);
        UUID zeta = party(owner, "CUSTOMER", "Zeta Zero Limit", "0", null);
        UUID eta = party(owner, "CUSTOMER", "Eta Credit Side", "500", 30);
        UUID merged = party(owner, "CUSTOMER", "Merged Away", "1000", 30);
        UUID supplier = party(owner, "SUPPLIER", "Synthetic Supplier", "1000", 30);
        opening(owner, eta, "100", "CR");
        invoice(owner, books, alpha, "INV/1", today.minusDays(45), "POSTED", "600"); // due 15 days ago
        creditNote(owner, books, alpha, "CN/1", today.minusDays(1), "POSTED", "ADJUST_OUTSTANDING", "100");
        invoice(owner, books, alpha, "INV/X", today.minusDays(60), "CANCELLED", "9999");
        invoice(owner, books, alpha, "INV/D", today.minusDays(60), "DRAFT", "8888");
        invoice(owner, books, beta, "INV/2", today.minusDays(5), "POSTED", "850");
        invoice(owner, books, gamma, "INV/3", today.minusDays(1), "POSTED", "1200");
        invoice(owner, books, delta, "INV/4", today.minusDays(100), "POSTED", "300");
        invoice(owner, books, epsilon, "INV/5", today, "POSTED", "100");
        invoice(owner, books, zeta, "INV/6", today, "POSTED", "50");
        invoice(owner, books, merged, "INV/7", today, "POSTED", "70");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ?, merged_at = now() where id = ?", alpha, merged));
        Books otherBooks = books(other);
        UUID foreign = party(other, "CUSTOMER", "Foreign Customer", "10", 30);
        invoice(other, otherBooks, foreign, "INV/F", today, "POSTED", "5");

        call(get(BASE), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(7))
                .andExpect(jsonPath("$.asOf").value(today.toString()))
                .andExpect(jsonPath("$.limits.maxLimit").value("999999999.99"))
                .andExpect(jsonPath("$.limits.maxDays").value(365))
                .andExpect(jsonPath("$.limits.overrideMaxHours").value(24))
                .andExpect(jsonPath("$.limits.nearLimitPct").value("80"))
                .andExpect(jsonPath("$.summary.okCount").value(2))
                .andExpect(jsonPath("$.summary.nearLimitCount").value(1))
                .andExpect(jsonPath("$.summary.overLimitCount").value(2))
                .andExpect(jsonPath("$.summary.overdueCount").value(1))
                .andExpect(jsonPath("$.summary.noLimitCount").value(1))
                // biggest use first: zero limit that is used, gamma 120 %, beta 85 %, alpha 50 %, epsilon 10 %, eta 0 %, delta (no limit) last
                .andExpect(jsonPath("$.items[0].name").value("Zeta Zero Limit"))
                .andExpect(jsonPath("$.items[0].status").value("OVER_LIMIT"))
                .andExpect(jsonPath("$.items[0].utilisationPct").doesNotExist())
                .andExpect(jsonPath("$.items[0].outstanding").value("50.0000"))
                .andExpect(jsonPath("$.items[0].availableCredit").value("-50.0000"))
                .andExpect(jsonPath("$.items[1].name").value("Gamma Customer"))
                .andExpect(jsonPath("$.items[1].status").value("OVER_LIMIT"))
                .andExpect(jsonPath("$.items[1].creditLimit").value("1000.0000"))
                .andExpect(jsonPath("$.items[1].outstanding").value("1200.0000"))
                .andExpect(jsonPath("$.items[1].availableCredit").value("-200.0000"))
                .andExpect(jsonPath("$.items[1].utilisationPct").value("120.00"))
                .andExpect(jsonPath("$.items[1].oldestInvoiceAgeDays").value(1))
                .andExpect(jsonPath("$.items[1].overdueAmount").value("0.0000"))
                .andExpect(jsonPath("$.items[2].name").value("Beta Customer"))
                .andExpect(jsonPath("$.items[2].status").value("NEAR_LIMIT"))
                .andExpect(jsonPath("$.items[2].availableCredit").value("150.0000"))
                .andExpect(jsonPath("$.items[2].utilisationPct").value("85.00"))
                .andExpect(jsonPath("$.items[2].oldestInvoiceAgeDays").value(5))
                .andExpect(jsonPath("$.items[3].name").value("Alpha Medicals"))
                .andExpect(jsonPath("$.items[3].type").value("RETAILER"))
                .andExpect(jsonPath("$.items[3].status").value("OVERDUE"))
                .andExpect(jsonPath("$.items[3].outstanding").value("500.0000"))
                .andExpect(jsonPath("$.items[3].availableCredit").value("500.0000"))
                .andExpect(jsonPath("$.items[3].utilisationPct").value("50.00"))
                .andExpect(jsonPath("$.items[3].oldestInvoiceAgeDays").value(45))
                .andExpect(jsonPath("$.items[3].overdueAmount").value("500.0000"))
                .andExpect(jsonPath("$.items[3].creditDays").value(30))
                .andExpect(jsonPath("$.items[4].name").value("Epsilon Stores"))
                .andExpect(jsonPath("$.items[4].status").value("OK"))
                .andExpect(jsonPath("$.items[4].utilisationPct").value("10.00"))
                .andExpect(jsonPath("$.items[5].name").value("Eta Credit Side"))
                .andExpect(jsonPath("$.items[5].status").value("OK"))
                .andExpect(jsonPath("$.items[5].outstanding").value("0.0000"))
                .andExpect(jsonPath("$.items[5].availableCredit").value("500.0000"))
                .andExpect(jsonPath("$.items[5].oldestInvoiceAgeDays").doesNotExist())
                .andExpect(jsonPath("$.items[6].name").value("Delta Customer"))
                .andExpect(jsonPath("$.items[6].status").value("NO_LIMIT"))
                .andExpect(jsonPath("$.items[6].creditLimit").doesNotExist())
                .andExpect(jsonPath("$.items[6].availableCredit").doesNotExist())
                .andExpect(jsonPath("$.items[6].outstanding").value("300.0000"))
                .andExpect(jsonPath("$.items[6].oldestInvoiceAgeDays").value(100))
                .andExpect(jsonPath("$.items[6].overdueAmount").value("300.0000"));
        // The outstanding equals the customer ledger's closing balance, to four places.
        call(get("/api/v1/customers/" + alpha + "/ledger"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.outstanding").value("500.0000"));

        call(get(BASE + "?status=OVER_LIMIT"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].name").value("Zeta Zero Limit"))
                .andExpect(jsonPath("$.summary.okCount").value(2));
        call(get(BASE + "?status=no_limit"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(7));
        call(get(BASE + "?q=alp"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Medicals"))
                .andExpect(jsonPath("$.summary.overdueCount").value(1)).andExpect(jsonPath("$.summary.okCount").value(0));
        call(get(BASE + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=merged"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=supplier"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?size=3&page=1"), owner).andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Medicals")).andExpect(jsonPath("$.totalPages").value(3));
        call(get(BASE + "?size=3&page=2"), owner).andExpect(jsonPath("$.items.length()").value(1));
        call(get(BASE + "?size=3&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(7));
        call(get(BASE + "?status=NOPE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_CREDIT_STATUS_INVALID"));
        call(get(BASE + "?size=51"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?q=" + "x".repeat(101)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_CREDIT_SEARCH_INVALID"));

        // Another business sees only its own customers.
        call(get(BASE), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Foreign Customer"))
                .andExpect(jsonPath("$.items[0].outstanding").value("5.0000"));
        assertThat(supplier).isNotNull();
        assertThat(foreign).isNotNull();
    }

    @Test
    void changingLimitAndDaysNeedsAReasonIsVersionedAuditedAndInTheHistory() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credterms", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Terms Customer", "1000", 30);
        UUID supplier = party(owner, "SUPPLIER", "Terms Supplier", null, null);
        UUID merged = party(owner, "CUSTOMER", "Terms Merged", "100", 10);
        UUID survivor = party(owner, "CUSTOMER", "Terms Survivor", null, null);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ?, merged_at = now() where id = ?", survivor, merged));
        String v0 = version(owner, customer);

        call(put(BASE + "/" + customer + "/terms").header("If-Match", v0).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"2500.50\",\"creditDays\":45,\"reason\":\"Good payer for two years\"}"), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"" + (Long.parseLong(v0.replace("\"", "")) + 1) + "\""))
                .andExpect(jsonPath("$.creditLimit").value("2500.50")).andExpect(jsonPath("$.creditDays").value(45))
                .andExpect(jsonPath("$.name").value("Terms Customer"));
        call(get(BASE + "?q=terms customer"), owner).andExpect(jsonPath("$.items[0].creditLimit").value("2500.5000"))
                .andExpect(jsonPath("$.items[0].creditDays").value(45));

        // A stale version, a missing If-Match, and a malformed one.
        call(put(BASE + "/" + customer + "/terms").header("If-Match", v0).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"1\",\"creditDays\":1,\"reason\":\"Stale try\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(BASE + "/" + customer + "/terms").contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"1\",\"creditDays\":1,\"reason\":\"No header\"}"), owner)
                .andExpect(status().isPreconditionRequired());

        // History: who, what, from -> to, why.
        call(get(BASE + "/" + customer + "/history"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].kind").value("TERMS_CHANGED"))
                .andExpect(jsonPath("$[0].oldLimit").value("1000.00")).andExpect(jsonPath("$[0].newLimit").value("2500.50"))
                .andExpect(jsonPath("$[0].oldDays").value(30)).andExpect(jsonPath("$[0].newDays").value(45))
                .andExpect(jsonPath("$[0].reason").value("Good payer for two years"))
                .andExpect(jsonPath("$[0].by").isNotEmpty());
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CUSTOMER_CREDIT' and entity_id = '"
                + customer + "' and action = 'UPDATE'")).isEqualTo(1);

        // An unchanged save is a no-op: same version, no new audit entry.
        String v1 = version(owner, customer);
        call(put(BASE + "/" + customer + "/terms").header("If-Match", v1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"2500.5\",\"creditDays\":45,\"reason\":\"Nothing really\"}"), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", v1));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CUSTOMER_CREDIT' and entity_id = '"
                + customer + "'")).isEqualTo(1);

        // Removing the limit and the days.
        call(put(BASE + "/" + customer + "/terms").header("If-Match", v1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"\",\"reason\":\"Cash only from now on\"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.creditLimit").doesNotExist())
                .andExpect(jsonPath("$.creditDays").doesNotExist());
        call(get(BASE + "?q=terms customer"), owner).andExpect(jsonPath("$.items[0].status").value("NO_LIMIT"));
        call(get(BASE + "/" + customer + "/history"), owner).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].reason").value("Cash only from now on"))
                .andExpect(jsonPath("$[0].oldLimit").value("2500.50")).andExpect(jsonPath("$[0].newLimit").doesNotExist());

        // Validation: every rule answers 400 with its own code.
        String v2 = version(owner, customer);
        String url = BASE + "/" + customer + "/terms";
        for (String[] bad : new String[][] {
                { "{\"creditLimit\":\"abc\",\"reason\":\"Valid reason\"}", null },
                { "{\"creditLimit\":\"-5\",\"reason\":\"Valid reason\"}", null },
                { "{\"creditLimit\":\"1.234\",\"reason\":\"Valid reason\"}", null },
                { "{\"creditLimit\":\"1000000000.00\",\"reason\":\"Valid reason\"}", "PARTY_CREDIT_LIMIT_INVALID" },
                { "{\"creditLimit\":\"10\",\"creditDays\":366,\"reason\":\"Valid reason\"}", "PARTY_CREDIT_DAYS_INVALID" },
                { "{\"creditLimit\":\"10\",\"creditDays\":-1,\"reason\":\"Valid reason\"}", null },
                { "{\"creditLimit\":\"10\"}", null },
                { "{\"creditLimit\":\"10\",\"reason\":\"  \"}", null },
                { "{\"creditLimit\":\"10\",\"reason\":\"ab\"}", null },
                { "{\"creditLimit\":\"10\",\"reason\":\"" + "x".repeat(201) + "\"}", null } }) {
            ResultActions r = call(put(url).header("If-Match", v2).contentType(MediaType.APPLICATION_JSON).content(bad[0]), owner)
                    .andExpect(status().isBadRequest());
            if (bad[1] != null) {
                r.andExpect(jsonPath("$.code").value(bad[1]));
            }
        }
        // 365 days and a 999999999.99 limit are fine; a limit of 0 is allowed.
        call(put(url).header("If-Match", v2).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"999999999.99\",\"creditDays\":365,\"reason\":\"Top of the range\"}"), owner)
                .andExpect(status().isOk());
        call(put(url).header("If-Match", version(owner, customer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"0\",\"creditDays\":0,\"reason\":\"Stop credit\"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.creditLimit").value("0.00")).andExpect(jsonPath("$.creditDays").value(0));

        // A merged customer can't be changed; a supplier is not a customer here.
        call(put(BASE + "/" + merged + "/terms").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"10\",\"reason\":\"Valid reason\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_MERGED"));
        for (UUID id : new UUID[] { supplier, UUID.randomUUID() }) {
            call(put(BASE + "/" + id + "/terms").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"creditLimit\":\"10\",\"reason\":\"Valid reason\"}"), owner)
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
            call(get(BASE + "/" + id + "/history"), owner).andExpect(status().isNotFound());
        }
    }

    @Test
    void overridesGrantOneAtATimeRevokeAndExpireOnTheDatabaseClock() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credover", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Override Customer", "1000", 30);
        UUID noLimit = party(owner, "CUSTOMER", "No Limit Customer", null, 30);
        String url = BASE + "/" + customer + "/overrides";

        String granted = call(post(url).contentType(MediaType.APPLICATION_JSON).content(override("500", hours(2), "Urgent order for a clinic")), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.amount").value("500.00")).andExpect(jsonPath("$.reason").value("Urgent order for a clinic"))
                .andExpect(jsonPath("$.grantedBy").isNotEmpty()).andReturn().getResponse().getContentAsString();
        String first = JsonPath.read(granted, "$.id");
        call(get(BASE + "?q=override customer"), owner).andExpect(jsonPath("$.items[0].override.id").value(first))
                .andExpect(jsonPath("$.items[0].override.amount").value("500.0000"));
        // One at a time.
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(override("100", hours(1), "Second try now")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_CREDIT_OVERRIDE_EXISTS"));
        call(get(url), owner).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("ACTIVE"));

        call(post(url + "/" + first + "/revoke"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.revokedBy").isNotEmpty());
        call(post(url + "/" + first + "/revoke"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTY_CREDIT_OVERRIDE_NOT_ACTIVE"));
        call(post(url + "/" + UUID.randomUUID() + "/revoke"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_CREDIT_OVERRIDE_NOT_FOUND"));
        call(get(BASE + "?q=override customer"), owner).andExpect(jsonPath("$.items[0].override").doesNotExist());

        // Rules on the grant.
        for (String[] bad : new String[][] {
                { override("0", hours(1), "Valid reason"), "400" }, { override("-1", hours(1), "Valid reason"), "400" },
                { override("1.234", hours(1), "Valid reason"), "400" }, { override("abc", hours(1), "Valid reason"), "400" },
                { override("100", hours(-1), "Valid reason"), "PARTY_CREDIT_OVERRIDE_UNTIL_INVALID" },
                { override("100", hours(25), "Valid reason"), "PARTY_CREDIT_OVERRIDE_UNTIL_INVALID" },
                { override("100", hours(1), "ab"), "400" },
                { "{\"amount\":\"100\",\"reason\":\"Valid reason\"}", "400" } }) {
            ResultActions r = call(post(url).contentType(MediaType.APPLICATION_JSON).content(bad[0]), owner)
                    .andExpect(status().isBadRequest());
            if (!"400".equals(bad[1])) {
                r.andExpect(jsonPath("$.code").value(bad[1]));
            }
        }
        call(post(BASE + "/" + noLimit + "/overrides").contentType(MediaType.APPLICATION_JSON)
                .content(override("100", hours(1), "Valid reason")), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_CREDIT_NO_LIMIT"));

        // Expiry is read off the database clock: an override that has run out shows EXPIRED, can't be revoked, and a new one may be granted.
        String shortLived = call(post(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":\"100\",\"validUntil\":\"" + Instant.now().plusSeconds(3) + "\",\"reason\":\"A very short window\"}"), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String second = JsonPath.read(shortLived, "$.id");
        Thread.sleep(3500);
        call(get(url), owner).andExpect(jsonPath("$[0].id").value(second)).andExpect(jsonPath("$[0].status").value("EXPIRED"));
        call(get(BASE + "?q=override customer"), owner).andExpect(jsonPath("$.items[0].override").doesNotExist());
        call(post(url + "/" + second + "/revoke"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTY_CREDIT_OVERRIDE_NOT_ACTIVE"));
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> gate.activeOverride(owner.tenantId(), customer))).isEmpty();
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(override("250", hours(1), "Fresh approval now")), owner)
                .andExpect(status().isCreated());
        call(get(url), owner).andExpect(jsonPath("$.length()").value(3)).andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[1].status").value("EXPIRED")).andExpect(jsonPath("$[2].status").value("REVOKED"));

        // History carries the grants and the revoke.
        call(get(BASE + "/" + customer + "/history"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.kind == 'OVERRIDE_GRANTED')]", hasSize(3)))
                .andExpect(jsonPath("$[?(@.kind == 'OVERRIDE_REVOKED')]", hasSize(1)));
    }

    @Test
    void billCountAndBillAgeStopAPostedCreditInvoiceAndStandingSaysWhy() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credrules", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "credrulesb", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Rule Customer", "100000", 30);
        invoice(owner, books, customer, "INV/1", LocalDate.now(IST).minusDays(40), "POSTED", "100");

        String terms = BASE + "/" + customer + "/terms";
        call(put(terms).header(HttpHeaders.IF_MATCH, version(owner, customer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"100000\",\"creditDays\":30,\"maxOpenBills\":1,\"maxBillAgeDays\":20,"
                        + "\"reason\":\"Tighter terms\"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxOpenBills").value(1));
        call(get(BASE + "/" + customer + "/standing"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.openBills").value(1)).andExpect(jsonPath("$.oldestBillDays").value(40))
                .andExpect(jsonPath("$.warnings.length()").value(2));
        call(get(BASE + "/" + customer + "/standing"), other).andExpect(status().isNotFound());

        UUID draft = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, payment_mode_label, status, taxable_total, grand_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'INV/2', current_date, ?, 'Rule Customer', 'CREDIT', 'DRAFT', 10, 10, now(), now())""",
                draft, owner.tenantId(), books.branch(), books.company(), books.fy(), customer));
        String post = "/api/v1/sales/invoices/" + draft + "/post";
        call(post(post).header(HttpHeaders.IF_MATCH, "\"0\""), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CREDIT_LIMIT_EXCEEDED"));

        // An override lets this one bill through, rules and all.
        call(post(BASE + "/" + customer + "/overrides").contentType(MediaType.APPLICATION_JSON)
                .content(override("50", hours(2), "Owner approved by phone")), owner).andExpect(status().isCreated());
        call(post(post).header(HttpHeaders.IF_MATCH, "\"0\""), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));
        call(get(BASE + "/" + customer + "/overrides"), owner).andExpect(jsonPath("$[0].status").value("USED"));
    }

    @Test
    void theNewLimitsRejectOutOfRangeValuesAndOverdueBlocksOnlyWhenTheBusinessTurnsItOn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credovd", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Late Customer", "100000", 30);
        invoice(owner, books, customer, "INV/1", LocalDate.now(IST).minusDays(40), "POSTED", "100");

        for (String bad : new String[] { "\"maxOpenBills\":0", "\"maxOpenBills\":1001", "\"maxBillAgeDays\":0",
                "\"maxBillAgeDays\":3661" }) {
            call(put(BASE + "/" + customer + "/terms").header(HttpHeaders.IF_MATCH, version(owner, customer))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"creditLimit\":\"100000\"," + bad + ",\"reason\":\"Valid reason\"}"), owner)
                    .andExpect(status().isBadRequest());
        }

        call(get(BASE + "/" + customer + "/standing"), owner).andExpect(jsonPath("$.warnings.length()").value(0));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'credit.block_on_overdue', 'true', now())",
                owner.tenantId()));
        call(get(BASE + "/" + customer + "/standing"), owner)
                .andExpect(jsonPath("$.warnings[0]").value("Customer is overdue on earlier bills."));
        assertThat(enforce(owner, customer, "100", "0", "10", Uuids.v7()).allowed()).isFalse();
    }

    @Test
    void theCreditGateLetsOneBillThroughOnAnOverrideAndUsesItUp() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credgate", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Gate Customer", "1000", 30);
        UUID unlimited = party(owner, "CUSTOMER", "Gate Unlimited", null, null);
        UUID docA = Uuids.v7();
        UUID docB = Uuids.v7();
        UUID docC = Uuids.v7();
        String url = BASE + "/" + customer + "/overrides";

        // Within the limit: allowed, nothing used. No limit: allowed whatever is owed.
        var within = enforce(owner, customer, "500", "100", "300", docA);
        assertThat(within.allowed()).isTrue();
        assertThat(within.overrideUsed()).isFalse();
        assertThat(within.exposure()).isEqualByComparingTo("900");
        assertThat(within.limit()).isEqualByComparingTo("1000");
        assertThat(enforce(owner, unlimited, "999999", "0", "999999", docA).allowed()).isTrue();

        // Over the limit with no override: refused, and the gate changes nothing.
        var refused = enforce(owner, customer, "900", "0", "300", docA);
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.exposure()).isEqualByComparingTo("1200");

        // An override of 400 lets a bill of 300 through, once.
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(override("400", hours(2), "Clinic needs it today")), owner)
                .andExpect(status().isCreated());
        // A bigger bill than the override covers is still refused and the override stays.
        assertThat(enforce(owner, customer, "900", "0", "450", docB).allowed()).isFalse();
        call(get(url), owner).andExpect(jsonPath("$[0].status").value("ACTIVE"));
        // Within the limit does not touch the override either.
        assertThat(enforce(owner, customer, "100", "0", "100", docB).overrideUsed()).isFalse();
        call(get(url), owner).andExpect(jsonPath("$[0].status").value("ACTIVE"));

        var used = enforce(owner, customer, "900", "0", "300", docB);
        assertThat(used.allowed()).isTrue();
        assertThat(used.overrideUsed()).isTrue();
        assertThat(used.exposure()).isEqualByComparingTo("1200");
        call(get(url), owner).andExpect(jsonPath("$[0].status").value("USED")).andExpect(jsonPath("$[0].usedAmount").value("300.00"))
                .andExpect(jsonPath("$[0].usedDocumentId").value(docB.toString())).andExpect(jsonPath("$[0].usedAt").isNotEmpty());
        // Used up: the next over-limit bill is refused again.
        assertThat(enforce(owner, customer, "1200", "0", "50", docC).allowed()).isFalse();
        call(get(BASE + "?q=gate customer"), owner).andExpect(jsonPath("$.items[0].override").doesNotExist());
        call(get(BASE + "/" + customer + "/history"), owner).andExpect(jsonPath("$[?(@.kind == 'OVERRIDE_USED')]", hasSize(1)));

        // If the invoice's transaction fails, the override is given back (it is used inside that transaction).
        call(post(url).contentType(MediaType.APPLICATION_JSON).content(override("400", hours(2), "Second clinic order")), owner)
                .andExpect(status().isCreated());
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> new org.springframework.transaction.support.TransactionTemplate(txManager)
                .execute(s -> {
                    gate.enforce(owner.tenantId(), customer, new BigDecimal("900"), BigDecimal.ZERO, new BigDecimal("300"), docC);
                    throw new IllegalStateException("posting failed after the credit check");
                }))).isInstanceOf(IllegalStateException.class);
        call(get(url), owner).andExpect(jsonPath("$[0].status").value("ACTIVE"));

        // The database backstop: what was granted never changes and a finished override never reopens.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update credit_override set amount = amount + 1 where party_id = ?", customer)))
                .hasMessageContaining("what was granted cannot change");
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update credit_override set status = 'ACTIVE', remaining = amount, used_at = null, used_amount = null "
                        + "where party_id = ? and status = 'USED'", customer)))
                .hasMessageContaining("finished override cannot change");
    }

    @Test
    void aCustomerGroupsCreditTermsApplyWhereTheCustomerHasNoneOfTheirOwn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "credgrp", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "credgrpb", "items-terms");
        Books books = books(owner);
        LocalDate today = LocalDate.now(IST);
        UUID group = group(owner, "Hospitals", "1000", 30);
        UUID viaGroup = party(owner, "CUSTOMER", "Grp Inherits", null, null);
        UUID ownWins = party(owner, "CUSTOMER", "Grp Own Wins", "400", 5);
        UUID ownZero = party(owner, "CUSTOMER", "Grp Own Zero", "0", null);
        UUID noGroup = party(owner, "CUSTOMER", "Grp No Group", null, null);
        UUID supplier = party(owner, "SUPPLIER", "Grp Supplier", null, null);
        for (UUID id : new UUID[] {viaGroup, ownWins, ownZero}) {
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                    "update party set party_group_id = ? where id = ?", group, id));
        }
        invoice(owner, books, viaGroup, "INV/G1", today.minusDays(40), "POSTED", "900");
        invoice(owner, books, ownWins, "INV/G2", today.minusDays(40), "POSTED", "100");

        // Credit list: the group's limit and days are the effective ones, the status uses them, the own values stay empty.
        call(get(BASE + "?q=grp inherits"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].creditLimit").value("1000.0000"))
                .andExpect(jsonPath("$.items[0].creditDays").value(30))
                .andExpect(jsonPath("$.items[0].creditLimitSource").value("GROUP"))
                .andExpect(jsonPath("$.items[0].creditDaysSource").value("GROUP"))
                .andExpect(jsonPath("$.items[0].groupName").value("Hospitals"))
                .andExpect(jsonPath("$.items[0].ownCreditLimit").doesNotExist())
                .andExpect(jsonPath("$.items[0].ownCreditDays").doesNotExist())
                .andExpect(jsonPath("$.items[0].availableCredit").value("100.0000"))
                .andExpect(jsonPath("$.items[0].utilisationPct").value("90.00"))
                .andExpect(jsonPath("$.items[0].overdueAmount").value("900.0000"))
                .andExpect(jsonPath("$.items[0].status").value("OVERDUE"));
        // Own value wins, and says so.
        call(get(BASE + "?q=grp own wins"), owner)
                .andExpect(jsonPath("$.items[0].creditLimit").value("400.0000"))
                .andExpect(jsonPath("$.items[0].creditDays").value(5))
                .andExpect(jsonPath("$.items[0].creditLimitSource").value("OWN"))
                .andExpect(jsonPath("$.items[0].ownCreditLimit").value("400.0000"))
                .andExpect(jsonPath("$.items[0].ownCreditDays").value(5));
        // Own 0 means no credit: it does not fall back to the group's 1000; the days (not set) do.
        call(get(BASE + "?q=grp own zero"), owner)
                .andExpect(jsonPath("$.items[0].creditLimit").value("0.0000"))
                .andExpect(jsonPath("$.items[0].creditLimitSource").value("OWN"))
                .andExpect(jsonPath("$.items[0].creditDays").value(30))
                .andExpect(jsonPath("$.items[0].creditDaysSource").value("GROUP"));
        // No group, no own terms: no limit.
        call(get(BASE + "?q=grp no group"), owner)
                .andExpect(jsonPath("$.items[0].creditLimit").doesNotExist())
                .andExpect(jsonPath("$.items[0].creditLimitSource").value("NONE"))
                .andExpect(jsonPath("$.items[0].status").value("NO_LIMIT"))
                .andExpect(jsonPath("$.items[0].groupName").doesNotExist());

        // Outstanding: the due date uses the group's 30 days (invoice 40 days ago, due 10 days ago), the own 5 days win.
        call(get("/api/v1/customers/" + viaGroup + "/outstanding"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.creditDays").value(30))
                .andExpect(jsonPath("$.invoices[0].dueDate").value(today.minusDays(10).toString()));
        call(get("/api/v1/customers/" + ownWins + "/outstanding"), owner)
                .andExpect(jsonPath("$.customer.creditDays").value(5))
                .andExpect(jsonPath("$.invoices[0].dueDate").value(today.minusDays(35).toString()));

        // The credit gate enforces the group's limit; the own limit wins; an own 0 refuses any credit; no limit allows.
        assertThat(enforce(owner, viaGroup, "900", "0", "100", Uuids.v7()).allowed()).isTrue();
        var over = enforce(owner, viaGroup, "900", "0", "200", Uuids.v7());
        assertThat(over.allowed()).isFalse();
        assertThat(over.limit()).isEqualByComparingTo("1000");
        assertThat(enforce(owner, ownWins, "300", "0", "200", Uuids.v7()).allowed()).isFalse();
        assertThat(enforce(owner, ownZero, "0", "0", "1", Uuids.v7()).allowed()).isFalse();
        assertThat(enforce(owner, noGroup, "999999", "0", "1", Uuids.v7()).allowed()).isTrue();
        // An override can be granted on the group's limit.
        call(post(BASE + "/" + viaGroup + "/overrides").contentType(MediaType.APPLICATION_JSON)
                .content(override("300", hours(2), "Hospital needs it today")), owner).andExpect(status().isCreated());
        assertThat(enforce(owner, viaGroup, "900", "0", "200", Uuids.v7()).overrideUsed()).isTrue();

        // The party terms read: stored (own) values next to the effective ones and where they come from.
        call(get("/api/v1/parties/" + viaGroup + "/terms"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.creditLimit").doesNotExist())
                .andExpect(jsonPath("$.effectiveCreditLimit").value("1000.00"))
                .andExpect(jsonPath("$.effectiveCreditDays").value(30))
                .andExpect(jsonPath("$.creditTermsSource").value("GROUP"));
        call(get("/api/v1/parties/" + ownWins + "/terms"), owner)
                .andExpect(jsonPath("$.creditLimit").value("400.00")).andExpect(jsonPath("$.creditDays").value(5))
                .andExpect(jsonPath("$.effectiveCreditLimit").value("400.00"))
                .andExpect(jsonPath("$.creditTermsSource").value("OWN"));
        call(get("/api/v1/parties/" + noGroup + "/terms"), owner)
                .andExpect(jsonPath("$.effectiveCreditLimit").doesNotExist())
                .andExpect(jsonPath("$.creditTermsSource").value("NONE"));
        call(get("/api/v1/parties/" + supplier + "/terms"), owner)
                .andExpect(jsonPath("$.creditTermsSource").doesNotExist());

        // Setting terms stores the customer's own values only; clearing them (empty limit, no days) goes back to the group's.
        call(put(BASE + "/" + viaGroup + "/terms").contentType(MediaType.APPLICATION_JSON).header("If-Match", version(owner, viaGroup))
                .content("{\"creditLimit\":\"250\",\"creditDays\":7,\"reason\":\"Agreed with the hospital\"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.creditLimit").value("250.00"));
        call(get(BASE + "?q=grp inherits"), owner).andExpect(jsonPath("$.items[0].creditLimit").value("250.0000"))
                .andExpect(jsonPath("$.items[0].creditLimitSource").value("OWN"));
        call(put(BASE + "/" + viaGroup + "/terms").contentType(MediaType.APPLICATION_JSON).header("If-Match", version(owner, viaGroup))
                .content("{\"creditLimit\":\"\",\"reason\":\"Back to the group terms\"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.creditLimit").doesNotExist());
        call(get(BASE + "?q=grp inherits"), owner).andExpect(jsonPath("$.items[0].creditLimit").value("1000.0000"))
                .andExpect(jsonPath("$.items[0].creditLimitSource").value("GROUP"));

        // Another business sees none of it.
        call(get(BASE + "?q=grp"), other).andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/customers/" + viaGroup + "/outstanding"), other).andExpect(status().isNotFound());
        call(get("/api/v1/parties/" + viaGroup + "/terms"), other).andExpect(status().isNotFound());
        UUID foreignGroup = group(other, "Hospitals", "5", 1);
        UUID foreign = party(other, "CUSTOMER", "Grp Foreign", null, null);
        TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.update(
                "update party set party_group_id = ? where id = ?", foreignGroup, foreign));
        assertThat(enforce(owner, foreign, "100", "0", "100", Uuids.v7()).allowed()).isTrue();
        call(get(BASE + "?q=grp foreign"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=grp foreign"), other).andExpect(jsonPath("$.items[0].creditLimit").value("5.0000"));
    }

    @Autowired
    org.springframework.transaction.PlatformTransactionManager txManager;

    @Test
    void anotherTenantAndEveryRoleAreHandledOnEveryEndpoint() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "credxa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "credxb", "items-terms");
        UUID customer = party(a, "CUSTOMER", "Tenant A Customer", "1000", 30);
        String v = version(a, customer);
        UUID overrideId = UUID.fromString(JsonPath.read(call(post(BASE + "/" + customer + "/overrides")
                .contentType(MediaType.APPLICATION_JSON).content(override("100", hours(1), "Valid reason")), a)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Tenant B: the same 404 on every endpoint, and A's customer is not in B's list.
        call(put(BASE + "/" + customer + "/terms").header("If-Match", v).contentType(MediaType.APPLICATION_JSON)
                .content("{\"creditLimit\":\"1\",\"reason\":\"Valid reason\"}"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
        call(get(BASE + "/" + customer + "/history"), b).andExpect(status().isNotFound());
        call(get(BASE + "/" + customer + "/overrides"), b).andExpect(status().isNotFound());
        call(post(BASE + "/" + customer + "/overrides").contentType(MediaType.APPLICATION_JSON)
                .content(override("100", hours(1), "Valid reason")), b).andExpect(status().isNotFound());
        call(post(BASE + "/" + customer + "/overrides/" + overrideId + "/revoke"), b).andExpect(status().isNotFound());
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/" + customer + "/overrides"), a).andExpect(jsonPath("$[0].status").value("ACTIVE"));
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> gate.activeOverride(b.tenantId(), customer))).isEmpty();

        // Roles: OWNER and ACCOUNTANT do everything; nobody else has even the read.
        String accountant = staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(BASE).header("Authorization", accountant)).andExpect(status().isOk());
        mvc.perform(get(BASE + "/" + customer + "/history").header("Authorization", accountant)).andExpect(status().isOk());
        mvc.perform(get(BASE + "/" + customer + "/overrides").header("Authorization", accountant)).andExpect(status().isOk());
        mvc.perform(put(BASE + "/" + customer + "/terms").header("Authorization", accountant).header("If-Match", v)
                .contentType(MediaType.APPLICATION_JSON).content("{\"creditLimit\":\"2000\",\"reason\":\"Accountant review\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(BASE + "/" + customer + "/overrides/" + overrideId + "/revoke").header("Authorization", accountant))
                .andExpect(status().isOk());
        mvc.perform(post(BASE + "/" + customer + "/overrides").header("Authorization", accountant)
                .contentType(MediaType.APPLICATION_JSON).content(override("100", hours(1), "Accountant approval")))
                .andExpect(status().isCreated());
        for (String role : new String[] { "AUDITOR", "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + customer + "/history").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/" + customer + "/overrides").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(put(BASE + "/" + customer + "/terms").header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"creditLimit\":\"1\",\"reason\":\"Valid reason\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + customer + "/overrides").header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON).content(override("1", hours(1), "Valid reason")))
                    .andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + customer + "/overrides/" + overrideId + "/revoke").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(put(BASE + "/" + customer + "/terms").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private static String override(String amount, Instant until, String reason) {
        return "{\"amount\":\"" + amount + "\",\"validUntil\":\"" + until + "\",\"reason\":\"" + reason + "\"}";
    }

    private static Instant hours(int h) {
        return Instant.now().plusSeconds(h * 3600L);
    }

    private CreditGate.Decision enforce(SignedUp who, UUID customer, String outstanding, String unposted, String bill,
            UUID document) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> gate.enforce(who.tenantId(), customer,
                new BigDecimal(outstanding), new BigDecimal(unposted), new BigDecimal(bill), document));
    }

    private String version(SignedUp who, UUID customer) {
        Long v = TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForObject("select version from party where id = ?", Long.class, customer));
        return "\"" + v + "\"";
    }

    private Integer count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String type, String name, String limit, Integer days) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, credit_limit, credit_days, created_at, updated_at)
                values (?, ?, ?, ?, true, ?::numeric, ?, ?, ?)""", id, who.tenantId(), type, name, limit, days, now, now));
        return id;
    }

    private UUID group(SignedUp who, String name, String limit, Integer days) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party_group (id, tenant_id, name, credit_limit, credit_days, is_active, created_at, updated_at)
                values (?, ?, ?, ?::numeric, ?, true, ?, ?)""", id, who.tenantId(), name, limit, days, now, now));
        return id;
    }

    private void opening(SignedUp who, UUID party, String amount, String side) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set opening_balance = ?::numeric, opening_side = ? where id = ?", amount, side, party));
    }

    /** A header-only invoice: the ledger reads the grand total. A null customer is a walk-in bill. */
    private void invoice(SignedUp who, Books books, UUID customer, String docNo, LocalDate date, String status,
            String grand) {
        UUID branch = books.branch();
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.company(), books.fy(), docNo, date.toString(), customer, status, grand,
                grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Synthetic test cancel" : null));
    }

    private void creditNote(SignedUp who, Books books, UUID customer, String docNo, LocalDate date,
            String status, String settleMode, String grand) {
        UUID branch = books.branch();
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                    settle_mode, status, taxable_total, grand_total, posted_at, cancelled_at, cancel_reason,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date.toString(), customer, settleMode, status, grand, grand,
                posted ? Timestamp.from(Instant.now()) : null, cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Synthetic test cancel" : null));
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
