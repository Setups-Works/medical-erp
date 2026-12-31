package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Callable;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Supplier claims (/purchase/claims, RET-04) on PostgreSQL 17: raise a claim with a number from the series, list /
 * filter / detail, the lifecycle (send, settle with a credit note, refuse, cancel), every validation, idempotency, the
 * database CHECKs, permissions and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierClaimIntegrationTest {

    private static final String BASE = "/api/v1/supplier-claims";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    Clock clock; // UTC, like the service: the test's idea of "today" must be the service's

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void anOpenClaimCanBeChangedUnderItsVersionAndAClosedOneCannot() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sup-edit", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "sup-edit-two", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "EDT");
        UUID party1 = party(owner, "First Party", true);
        UUID party2 = party(owner, "Second Party", true);
        UUID item1 = item(owner, "Test Edit Tablet", true);
        String id = createClaim(owner, party1, item1);
        String change = body(party2, null, "BREAKAGE", "Changed", line(item1, "NEW-1", expiry(), "2", "5", null), line(item1, "NEW-2", expiry(), "1", "2.5", null));

        call(put("/api/v1/supplier-claims/" + id).contentType(JSON).content(change), owner)
                .andExpect(status().isPreconditionRequired());
        call(put(BASE + "/" + id).header("If-Match", "\"7\"").contentType(JSON).content(change), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(JSON).content(change), other)
                .andExpect(status().isNotFound());
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(JSON).content(
                body(party2, null, "BREAKAGE", "Changed", line(item1, "B-1", expiry(), "0", "5", null))), owner).andExpect(status().isBadRequest());
        String no = JsonPath.read(call(get(BASE + "/" + id), owner).andReturn().getResponse().getContentAsString(), "$.docNo");
        call(put(BASE + "/" + id).header("If-Match", "\"0\"").contentType(JSON).content(change), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.docNo").value(no)).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.supplier.name").value("Second Party"))
                .andExpect(jsonPath("$.claimType").value("BREAKAGE")).andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].batchNo").value("NEW-1")).andExpect(jsonPath("$.claimedTotal").value("12.5000"));
        assertThat(auditCount(owner)).isEqualTo(2);

        call(act(id, "submit", "1", null), owner).andExpect(status().isOk());
        call(put(BASE + "/" + id).header("If-Match", "\"2\"").contentType(JSON).content(change), owner)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_EDITABLE"));
    }

    @Test
    void raiseListFilterAndWalkTheLifecycleWithAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-main", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "CLM");
        UUID alpha = party(owner, "Alpha Distributors", true);
        UUID beta = party(owner, "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        int auditBefore = auditCount(owner);

        String first = call(post(BASE).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body(alpha, null, "expiry", "Lot recalled",
                        line(amox, "B-101", expiry(), "10", "12.5", "box dented"),
                        line(cetri, "C-7", LocalDate.now(clock).plusMonths(1).toString(), "2.5", "4", null))), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.docNo").value(Matchers.matchesPattern("CLM/\\d\\d-\\d\\d/00001")))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.claimType").value("EXPIRY"))
                .andExpect(jsonPath("$.claimTypeLabel").value("Expiry"))
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.docDate").value(LocalDate.now(clock).toString()))
                .andExpect(jsonPath("$.notes").value("Lot recalled"))
                .andExpect(jsonPath("$.claimedTotal").value("135.0000"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].qty").value("10.000"))
                .andExpect(jsonPath("$.lines[0].rate").value("12.5000"))
                .andExpect(jsonPath("$.lines[0].amount").value("125.0000"))
                .andExpect(jsonPath("$.lines[0].expired").value(true))
                .andExpect(jsonPath("$.lines[0].notes").value("box dented"))
                .andExpect(jsonPath("$.lines[1].amount").value("10.0000"))
                .andExpect(jsonPath("$.lines[1].expired").value(false))
                .andExpect(jsonPath("$.submittedAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");
        String second = createClaim(owner, beta, amox);
        call(get(BASE + "/" + second), owner).andExpect(jsonPath("$.docNo").value(Matchers.endsWith("/00002")));
        if (auditCount(owner) != auditBefore + 2) {
            throw new AssertionError("each create is audited once");
        }

        // List: newest first, the summary shape; filters.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.items[1].id").value(firstId))
                .andExpect(jsonPath("$.items[1].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].claimedTotal").value("135.0000"))
                .andExpect(jsonPath("$.items[1].creditAmount").doesNotExist());
        call(get(BASE + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=open"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=SETTLED"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?claimType=expiry"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?claimType=BREAKAGE"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=beta"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=clm/"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?from=" + LocalDate.now(clock).plusDays(1)), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?page=5&size=1"), owner).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(2));

        // Send it, then record the credit note (a part credit).
        call(act(firstId, "submit", "0", null), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submittedAt").exists());
        String today = LocalDate.now(clock).toString();
        call(act(firstId, "settle", "1", settleBody(" CN-77 ", today, "100.5")), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\"")).andExpect(jsonPath("$.status").value("SETTLED"))
                .andExpect(jsonPath("$.creditNoteNo").value("CN-77")).andExpect(jsonPath("$.creditNoteDate").value(today))
                .andExpect(jsonPath("$.creditAmount").value("100.5000")).andExpect(jsonPath("$.settledAt").exists())
                .andExpect(jsonPath("$.claimedTotal").value("135.0000"));
        call(get(BASE + "?status=SETTLED&q=cn-77"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].creditAmount").value("100.5000"));
        if (auditCount(owner) != auditBefore + 4) {
            throw new AssertionError("send and settle are audited");
        }
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.types[0].code").value("EXPIRY")).andExpect(jsonPath("$.types[1].code").value("BREAKAGE"))
                .andExpect(jsonPath("$.branches[0].name").value("Main shop")).andExpect(jsonPath("$.maxLines").value(200))
                .andExpect(jsonPath("$.statuses.length()").value(5));
    }

    @Test
    void refuseCancelAndTheStateMachineWithVersionsAndReasons() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-states", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "CLM");
        UUID supplier = party(owner, "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String today = LocalDate.now(clock).toString();

        // An open claim can be cancelled (with a reason) and then never changes again.
        String a = createClaim(owner, supplier, amox);
        call(act(a, "cancel", "0", "{\"reason\":\"  \"}"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_REASON_INVALID"));
        call(act(a, "cancel", "0", "{\"reason\":\"" + "x".repeat(201) + "\"}"), owner).andExpect(status().isBadRequest());
        call(act(a, "cancel", "5", "{\"reason\":\"wrong supplier\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(BASE + "/" + a + "/cancel").contentType(JSON).content("{\"reason\":\"wrong supplier\"}"), owner)
                .andExpect(status().isPreconditionRequired());
        call(act(a, "cancel", "0", "{\"reason\":\"wrong supplier\"}"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.closeReason").value("wrong supplier"))
                .andExpect(jsonPath("$.closedAt").exists());
        call(act(a, "cancel", "1", "{\"reason\":\"again\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_CANCELLABLE"));
        call(act(a, "submit", "1", null), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_SUBMITTABLE"));
        call(act(a, "settle", "1", settleBody("CN-1", today, "10")), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_ANSWERABLE"));
        call(act(a, "reject", "1", "{\"reason\":\"no\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_ANSWERABLE"));

        // A sent claim can be refused (reason kept) but not cancelled or sent again; a refused claim is final.
        String b = createClaim(owner, supplier, amox);
        call(act(b, "reject", "0", "{\"reason\":\"too early\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_ANSWERABLE"));
        call(act(b, "submit", "0", null), owner).andExpect(status().isOk());
        call(act(b, "submit", "1", null), owner).andExpect(status().isConflict());
        call(act(b, "cancel", "1", "{\"reason\":\"too late\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_CANCELLABLE"));
        call(act(b, "reject", "1", "{\"reason\":\"Supplier says out of policy\"}"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.closeReason").value("Supplier says out of policy"))
                .andExpect(jsonPath("$.submittedAt").exists());
        call(act(b, "settle", "2", settleBody("CN-2", today, "10")), owner).andExpect(status().isConflict());

        // Settling checks the credit note.
        String c = createClaim(owner, supplier, amox);
        call(act(c, "submit", "0", null), owner).andExpect(status().isOk());
        call(act(c, "settle", "1", settleBody("", today, "10")), owner).andExpect(status().isBadRequest());
        call(act(c, "settle", "1", settleBody("  ", today, "10")), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_CREDIT_NO_INVALID"));
        call(act(c, "settle", "1", settleBody("N".repeat(41), today, "10")), owner).andExpect(status().isBadRequest());
        call(act(c, "settle", "1", settleBody("CN-3", LocalDate.now(clock).plusDays(1).toString(), "10")), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_CREDIT_DATE_INVALID"));
        call(act(c, "settle", "1", settleBody("CN-3", LocalDate.now(clock).minusDays(1).toString(), "10")), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_CREDIT_DATE_INVALID"));
        call(act(c, "settle", "1", "{\"creditNoteNo\":\"CN-3\",\"creditAmount\":\"10\"}"), owner)
                .andExpect(status().isBadRequest());
        for (String amount : new String[] { "0", "-5", "1.12345", "abc", "10000000000" }) {
            call(act(c, "settle", "1", settleBody("CN-3", today, amount)), owner).andExpect(status().isBadRequest());
        }
        call(act(c, "settle", "1", settleBody("CN-3", today, "0.5")), owner).andExpect(status().isOk());
    }

    @Test
    void everyValidationRuleIsEnforced() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-rules", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "CLM");
        UUID supplier = party(owner, "Alpha Distributors", true);
        UUID inactiveSupplier = party(owner, "Closed Pharma", false);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID retired = item(owner, "Old medicine", false);
        String ok = line(amox, "B1", expiry(), "10", "5", null);

        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null)), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(supplier, null, null, null, ok)), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(supplier, null, "LOST", null, ok)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_TYPE_INVALID"));
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", "n".repeat(501), ok)), owner)
                .andExpect(status().isBadRequest());
        for (String qty : new String[] { "0", "-1", "100000", "1.2345", "abc", "" }) {
            call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                    line(amox, "B1", expiry(), qty, "5", null))), owner).andExpect(status().isBadRequest());
        }
        for (String rate : new String[] { "0", "-1", "1000000", "1.12345", "abc" }) {
            call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                    line(amox, "B1", expiry(), "1", rate, null))), owner).andExpect(status().isBadRequest());
        }
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(amox, "  ", expiry(), "1", "5", null))), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_BATCH_INVALID"));
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(amox, "B".repeat(31), expiry(), "1", "5", null))), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(amox, "B1", null, "1", "5", null))), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(amox, "B1", expiry(), "1", "5", "n".repeat(201)))), owner).andExpect(status().isBadRequest());
        // The same medicine + batch + expiry twice (case and spaces ignored) is one line too many.
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(amox, "B1", expiry(), "1", "5", null), line(amox, " b1 ", expiry(), "2", "5", null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_DUPLICATE_BATCH"))
                .andExpect(jsonPath("$.field").value("lines[1].batchNo"));
        // The same batch with another expiry date is a different batch.
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(amox, "B1", expiry(), "1", "5", null),
                line(amox, "B1", LocalDate.now(clock).minusMonths(2).toString(), "2", "5", null))), owner)
                .andExpect(status().isCreated());
        // Supplier and medicine rules.
        call(post(BASE).contentType(JSON).content(body(inactiveSupplier, null, "EXPIRY", null, ok)), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_SUPPLIER_INACTIVE"));
        call(post(BASE).contentType(JSON).content(body(UUID.randomUUID(), null, "EXPIRY", null, ok)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(retired, "B1", expiry(), "1", "5", null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_ITEM_INACTIVE"));
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(UUID.randomUUID(), "B1", expiry(), "1", "5", null))), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_ITEM_NOT_FOUND"));
        // Listing filters.
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_SEARCH_TOO_SHORT"));
        call(get(BASE + "?status=NOPE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_STATUS_INVALID"));
        call(get(BASE + "?claimType=NOPE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_TYPE_INVALID"));
        call(get(BASE + "?from=2026-12-05&to=2026-12-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_FOUND"));
    }

    @Test
    void idempotencyKeyReturnsTheFirstClaimAndAMissingSeriesIsAFriendlyConflict() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-idem", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "Alpha Distributors", true);
        UUID beta = party(owner, "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String ok = line(amox, "B1", expiry(), "10", "5", null);
        // No "Supplier claim" series yet: a friendly 409 and nothing saved.
        call(post(BASE).contentType(JSON).content(body(alpha, null, "EXPIRY", null, ok)), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        if (jdbcCount(owner, "select count(*) from supplier_claim") != 0) {
            throw new AssertionError("a refused create saves nothing");
        }
        series(owner, books.branch(), books.fy(), "CLM");
        String key = UUID.randomUUID().toString();
        String first = call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(alpha, null, "EXPIRY", null, ok)), owner).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(alpha, null, "EXPIRY", null, ok)),
                owner).andExpect(status().isOk()).andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(beta, null, "EXPIRY", null, ok)),
                owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        if (jdbcCount(owner, "select count(*) from supplier_claim") != 1) {
            throw new AssertionError("a replay makes no second claim");
        }
    }

    @Test
    void theSameKeySentTwiceAtOnceMakesOneClaimAndBothCallsAnswerWithIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-twice", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "TWC");
        String json = body(party(owner, "Alpha Distributors", true), null, "EXPIRY", null,
                line(item(owner, "Amoxicillin 250", true), "B1", expiry(), "10", "5", null));
        String key = UUID.randomUUID().toString();
        CyclicBarrier together = new CyclicBarrier(2);
        Callable<MockHttpServletResponse> send = () -> {
            together.await(20, TimeUnit.SECONDS);
            return call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                    .andReturn().getResponse();
        };
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MockHttpServletResponse> one = pool.submit(send);
            Future<MockHttpServletResponse> two = pool.submit(send);
            MockHttpServletResponse a = one.get(60, TimeUnit.SECONDS);
            MockHttpServletResponse b = two.get(60, TimeUnit.SECONDS);
            assertThat(List.of(a.getStatus(), b.getStatus())).containsExactlyInAnyOrder(201, 200);
            assertThat((String) JsonPath.read(a.getContentAsString(), "$.id"))
                    .isEqualTo(JsonPath.read(b.getContentAsString(), "$.id"));
        }
        assertThat(jdbcCount(owner, "select count(*) from supplier_claim")).isEqualTo(1);
    }

    @Test
    void branchesComeFromTheBranchesThePersonWorksAt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-branch", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "CLM");
        UUID second = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                second, owner.tenantId(), books.company()));
        UUID supplier = party(owner, "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String ok = line(amox, "B1", expiry(), "10", "5", null);
        // The owner works at both branches, so the branch must be named.
        call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null, ok)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_BRANCH_REQUIRED"));
        call(post(BASE).contentType(JSON).content(body(supplier, UUID.randomUUID().toString(), "EXPIRY", null, ok)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_BRANCH_INVALID"));
        // A manager at the head office only gets that branch without naming it, and can't use the other.
        String manager = staff(owner, "BRANCH_MANAGER", books.branch());
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content(body(supplier, null, "EXPIRY", null, ok))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.branchName").value("Main shop"));
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content(body(supplier, second.toString(), "EXPIRY", null, ok))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_BRANCH_INVALID"));
        // A person at no branch is told so.
        String nobody = staff(owner, "INVENTORY_MANAGER");
        mvc.perform(post(BASE).header("Authorization", nobody).contentType(JSON)
                .content(body(supplier, null, "EXPIRY", null, ok))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NO_BRANCH"));
    }

    @Test
    void theDatabaseHoldsTheInvariantsEvenWhenTheServiceIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clm-db", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        Timestamp now = Timestamp.from(Instant.now());
        UUID claim = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into supplier_claim (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, claim_type,
                                                status, claimed_total, created_at, updated_at)
                    values (?, ?, ?, ?, 'SC/1', current_date, ?, 'EXPIRY', 'OPEN', 10, ?, ?)""", claim, owner.tenantId(),
                    books.branch(), books.fy(), supplier, now, now);
            return null;
        });
        // A claim type outside the list, a bad status, a duplicate number.
        assertRejected(owner, "update supplier_claim set claim_type = 'LOST' where id = ?", claim);
        assertRejected(owner, "update supplier_claim set status = 'DONE' where id = ?", claim);
        assertRejected(owner, "update supplier_claim set claimed_total = -1 where id = ?", claim);
        assertRejected(owner, "update supplier_claim set notes = '   ' where id = ?", claim);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into supplier_claim (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, claim_type,
                                            created_at, updated_at)
                values (?, ?, ?, ?, 'SC/1', current_date, ?, 'EXPIRY', ?, ?)""", Uuids.v7(), owner.tenantId(),
                books.branch(), books.fy(), supplier, now, now))).isInstanceOf(DataIntegrityViolationException.class);
        // The status columns must agree with the status.
        assertRejected(owner, "update supplier_claim set status = 'SUBMITTED' where id = ?", claim);
        assertRejected(owner, "update supplier_claim set submitted_at = now() where id = ?", claim);
        assertRejected(owner, "update supplier_claim set status = 'SETTLED', submitted_at = now(), settled_at = now() where id = ?", claim);
        assertRejected(owner, "update supplier_claim set status = 'SETTLED', submitted_at = now(), settled_at = now(), "
                + "credit_note_no = 'C1', credit_note_date = current_date, credit_amount = 0 where id = ?", claim);
        assertRejected(owner, "update supplier_claim set status = 'CANCELLED', closed_at = now() where id = ?", claim);
        assertRejected(owner, "update supplier_claim set status = 'REJECTED', closed_at = now(), close_reason = 'no' where id = ?", claim);
        assertRejected(owner, "update supplier_claim set close_reason = 'no' where id = ?", claim);
        // Lines: quantity, rate, amount, batch, notes, duplicates.
        for (String bad : new String[] { "0, 5, 5", "100000, 5, 5", "1, 0, 5", "1, 1000000, 5", "1, 5, 0" }) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                    insert into supplier_claim_line (id, tenant_id, claim_id, line_no, item_id, batch_no, expiry_date,
                                                     qty, rate, amount, created_at, updated_at)
                    values (?, ?, ?, 1, ?, 'B1', current_date, %s, ?, ?)""".formatted(bad), Uuids.v7(), owner.tenantId(),
                    claim, amox, now, now))).as(bad).isInstanceOf(Exception.class);
        }
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into supplier_claim_line (id, tenant_id, claim_id, line_no, item_id, batch_no, expiry_date, qty,
                                                 rate, amount, created_at, updated_at)
                values (?, ?, ?, 1, ?, 'B1', current_date, 1, 5, 5, ?, ?)""", Uuids.v7(), owner.tenantId(), claim, amox,
                now, now));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into supplier_claim_line (id, tenant_id, claim_id, line_no, item_id, batch_no, expiry_date, qty,
                                                 rate, amount, created_at, updated_at)
                values (?, ?, ?, 2, ?, ' b1 ', current_date, 1, 5, 5, ?, ?)""", Uuids.v7(), owner.tenantId(), claim,
                amox, now, now))).isInstanceOf(DataIntegrityViolationException.class);
        // Another tenant can't point a line at this claim, nor the claim take another tenant's supplier.
        SignedUp other = CrossTenantSupport.signUp(mvc, "clm-db-other", "items-terms");
        UUID foreignItem = item(other, "Other item", true);
        assertThatThrownBy(() -> TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.update("""
                insert into supplier_claim_line (id, tenant_id, claim_id, line_no, item_id, batch_no, expiry_date, qty,
                                                 rate, amount, created_at, updated_at)
                values (?, ?, ?, 9, ?, 'X', current_date, 1, 5, 5, ?, ?)""", Uuids.v7(), other.tenantId(), claim,
                foreignItem, now, now))).isInstanceOf(DataIntegrityViolationException.class);
        UUID foreignSupplier = party(other, "Other supplier", true);
        assertRejected(owner, "update supplier_claim set party_id = '" + foreignSupplier + "' where id = ?", claim);
    }

    @Test
    void anotherTenantNeverSeesOrChangesAClaimAndTheListNeverLeaks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "clm-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "clm-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        series(a, booksA.branch(), booksA.fy(), "CLM");
        series(b, booksB.branch(), booksB.fy(), "CLM");
        UUID supplierA = party(a, "Tenant A Supplier", true);
        UUID supplierB = party(b, "Tenant B Supplier", true);
        UUID itemA = item(a, "Tenant A Medicine", true);
        UUID itemB = item(b, "Tenant B Medicine", true);
        String claimA = createClaim(a, supplierA, itemA);
        String claimB = createClaim(b, supplierB, itemB);

        // B can't read or change A's claim: the same 404 as for an id that never existed.
        call(get(BASE + "/" + claimA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_CLAIM_NOT_FOUND"));
        call(act(claimA, "submit", "0", null), b).andExpect(status().isNotFound());
        call(act(claimA, "cancel", "0", "{\"reason\":\"hostile\"}"), b).andExpect(status().isNotFound());
        call(act(claimA, "reject", "0", "{\"reason\":\"hostile\"}"), b).andExpect(status().isNotFound());
        call(act(claimA, "settle", "0", settleBody("CN-1", LocalDate.now(clock).toString(), "1")), b)
                .andExpect(status().isNotFound());
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(claimB));
        call(get(BASE + "?supplierId=" + supplierA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(jsonPath("$.totalItems").value(0));
        // B can't claim on A's supplier, A's medicine or A's branch.
        call(post(BASE).contentType(JSON).content(body(supplierA, null, "EXPIRY", null,
                line(itemB, "B1", expiry(), "1", "1", null))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplierB, null, "EXPIRY", null,
                line(itemA, "B1", expiry(), "1", "1", null))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_ITEM_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplierB, booksA.branch().toString(), "EXPIRY", null,
                line(itemB, "B1", expiry(), "1", "1", null))), b)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_CLAIM_BRANCH_INVALID"));
        // B's idempotency key can't replay A's claim.
        String key = UUID.randomUUID().toString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(supplierA, null, "EXPIRY", null,
                line(itemA, "B2", expiry(), "1", "1", null))), a).andExpect(status().isCreated());
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(supplierB, null, "EXPIRY", null,
                line(itemB, "B2", expiry(), "1", "1", null))), b).andExpect(status().isCreated());
        call(get(BASE + "/" + claimA), a).andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void permissionsViewManageAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "clm-perm", "items-terms");
        Books books = books(a);
        series(a, books.branch(), books.fy(), "CLM");
        UUID supplier = party(a, "Alpha Distributors", true);
        UUID amox = item(a, "Amoxicillin 250", true);
        String id = createClaim(a, supplier, amox);
        String createJson = body(supplier, null, "BREAKAGE", null, line(amox, "B-NEW", expiry(), "1", "1", null));

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/options")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).contentType(JSON).content(createJson)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + id + "/submit").header("If-Match", "\"0\"")).andExpect(status().isUnauthorized());

        // OWNER, BRANCH_MANAGER, INVENTORY_MANAGER and ACCOUNTANT (PAGES.md: OW BM IM AC) can view and manage.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(createJson))
                    .andExpect(status().isCreated());
        }
        // Everyone else is refused, on every endpoint.
        for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(createJson))
                    .andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + id + "/submit").header("Authorization", bearer).header("If-Match", "\"0\""))
                    .andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", bearer).contentType(JSON)
                    .header("If-Match", "\"0\"").content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        }
        call(get(BASE + "/" + id), a).andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.version").value(0));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String q(String v) {
        return v == null ? "null" : "\"" + v + "\"";
    }

    private static String line(UUID item, String batch, String expiry, String qty, String rate, String notes) {
        return "{\"itemId\":\"%s\",\"batchNo\":%s,\"expiryDate\":%s,\"qty\":%s,\"rate\":%s,\"notes\":%s}"
                .formatted(item, q(batch), q(expiry), q(qty), q(rate), q(notes));
    }

    private static String body(UUID supplier, String branch, String type, String notes, String... lines) {
        StringBuilder sb = new StringBuilder("{\"supplierId\":\"").append(supplier).append('"');
        if (branch != null) {
            sb.append(",\"branchId\":\"").append(branch).append('"');
        }
        if (type != null) {
            sb.append(",\"claimType\":\"").append(type).append('"');
        }
        if (notes != null) {
            sb.append(",\"notes\":\"").append(notes).append('"');
        }
        return sb.append(",\"lines\":[").append(String.join(",", lines)).append("]}").toString();
    }

    private String expiry() {
        return LocalDate.now(clock).minusMonths(1).toString();
    }

    private String createClaim(SignedUp who, UUID supplier, UUID item) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(supplier, null, "EXPIRY", null,
                line(item, "B-" + UUID.randomUUID().toString().substring(0, 6), expiry(), "10", "5", null))), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private String settleBody(String no, String date, String amount) {
        return "{\"creditNoteNo\":%s,\"creditNoteDate\":%s,\"creditAmount\":%s}".formatted(q(no), q(date), q(amount));
    }

    private MockHttpServletRequestBuilder act(String id, String action, String version, String json) {
        MockHttpServletRequestBuilder r = post(BASE + "/" + id + "/" + action).contentType(JSON)
                .header("If-Match", "\"" + version + "\"");
        return json == null ? r : r.content(json);
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'SUPPLIER_CLAIM'");
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void assertRejected(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** The owner sets the series up through the real endpoint (PLT-05), like a pharmacy would. */
    private void series(SignedUp owner, UUID branch, UUID fy, String prefix) throws Exception {
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"SUPPLIER_CLAIM\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
                        .formatted(branch, fy, prefix)), owner).andExpect(status().isCreated());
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
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String name, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, ?, ?, ?)""", id, who.tenantId(), name, active, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), name, active));
        return id;
    }

    /** A staff account with the role, working at the given branches. Returns its bearer. */
    private String staff(SignedUp owner, String role, UUID... branches) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(
                owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role),
                Instant.now())));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            for (UUID b : List.of(branches)) {
                jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                        user.getId(), owner.tenantId(), b);
            }
            return null;
        });
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
