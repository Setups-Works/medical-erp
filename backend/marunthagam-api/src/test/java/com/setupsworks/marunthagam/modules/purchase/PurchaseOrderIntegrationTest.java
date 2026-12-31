package com.setupsworks.marunthagam.modules.purchase;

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
 * Purchase orders (/purchase/orders, /purchase/orders/new, PUR-01) on PostgreSQL 17: create with a number from the
 * series, list / filter / detail, issue, cancel, versions, every validation, the database CHECKs, branch rules,
 * idempotency, audit, permissions and another tenant's data. The line limit is set to 3 here to test the
 * configuration. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.purchase.order.max-lines=3"
})
@AutoConfigureMockMvc
class PurchaseOrderIntegrationTest {

    private static final String BASE = "/api/v1/purchase-orders";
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
    void createListFilterAndDetailWithConsecutiveNumbersAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-main", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);

        String first = call(post(BASE).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body(alpha, null, null, "Deliver in the morning", line(amox, "10", "12.5"),
                        line(cetri, "2.5", "3.3333"))), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.matchesPattern("PO/\\d\\d-\\d\\d/00001")))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.docDate").value(LocalDate.now(clock).toString()))
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.notes").value("Deliver in the morning"))
                .andExpect(jsonPath("$.subtotal").value("133.3333"))
                .andExpect(jsonPath("$.issuedAt").doesNotExist())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].qty").value("10.000"))
                .andExpect(jsonPath("$.lines[0].rate").value("12.5000"))
                .andExpect(jsonPath("$.lines[0].amount").value("125.0000"))
                // 2.5 x 3.3333 = 8.33325: rounds half up to 8.3333 at 4 decimals.
                .andExpect(jsonPath("$.lines[1].amount").value("8.3333"))
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");
        String secondResponse = call(post(BASE).contentType(JSON)
                .content(body(beta, null, LocalDate.now(clock).plusDays(7).toString(), null, line(amox, "1", "0"))), owner)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00002")))
                .andExpect(jsonPath("$.expectedDate").value(LocalDate.now(clock).plusDays(7).toString()))
                .andExpect(jsonPath("$.subtotal").value("0.0000"))
                .andReturn().getResponse().getContentAsString();
        String secondId = JsonPath.read(secondResponse, "$.id");

        call(get(BASE + "/" + firstId), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.id").value(firstId));

        // List: both, newest first, the summary shape.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].id").value(secondId))
                .andExpect(jsonPath("$.items[0].supplierName").value("Beta Pharma"))
                .andExpect(jsonPath("$.items[0].lineCount").value(1))
                .andExpect(jsonPath("$.items[0].subtotal").value("0.0000"))
                .andExpect(jsonPath("$.items[1].id").value(firstId))
                .andExpect(jsonPath("$.items[1].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].subtotal").value("133.3333"))
                .andExpect(jsonPath("$.items[1].version").value(0))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[1].lines").doesNotExist());
        call(get(BASE + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId));
        call(get(BASE + "?q=beta"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(secondId));
        call(get(BASE + "?q=00002"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(secondId));
        call(get(BASE + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // a wildcard is not a wildcard
        call(get(BASE + "?status=DRAFT"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=issued"), owner).andExpect(jsonPath("$.totalItems").value(0));
        String today = LocalDate.now(clock).toString();
        call(get(BASE + "?from=" + today + "&to=" + today), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?from=" + LocalDate.now(clock).plusDays(1)), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?to=" + LocalDate.now(clock).minusDays(1)), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + books.branch()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + "?size=1&page=5"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "?q=b"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_SEARCH_TOO_SHORT"));
        call(get(BASE + "?status=SHIPPED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_STATUS_INVALID"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?from=notadate"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_FOUND"));

        // The new-order screen's options: the branch, the configured limits and the statuses.
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(1)).andExpect(jsonPath("$.branches[0].code").value("MAIN"))
                .andExpect(jsonPath("$.maxLines").value(3)).andExpect(jsonPath("$.notesMaxLength").value(500))
                .andExpect(jsonPath("$.reasonMaxLength").value(200))
                .andExpect(jsonPath("$.statuses[*]").value(org.hamcrest.Matchers.contains("DRAFT", "ISSUED", "CANCELLED")));

        assertThat(auditCount(owner)).isEqualTo(2);
        // Another number can't collide: the unique (tenant, branch, FY, doc_no) holds in the database too.
        assertThat(jdbcCount(owner, "select count(distinct doc_no) from purchase_order")).isEqualTo(2);
    }

    @Test
    void idempotencyKeyReturnsTheFirstOrderAndAnotherSupplierIsAMismatch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-idem", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String key = UUID.randomUUID().toString();
        String json = body(alpha, null, null, null, line(amox, "5", "10"));

        String created = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value((String) JsonPath.read(created, "$.id")))
                .andExpect(jsonPath("$.docNo").value((String) JsonPath.read(created, "$.docNo")));
        assertThat(jdbcCount(owner, "select count(*) from purchase_order")).isEqualTo(1);
        // The replay did not burn a number: the next new order is 00002.
        call(post(BASE).contentType(JSON).content(json), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00002")));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(beta, null, null, null, line(amox, "5", "10"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", "not-a-uuid").content(json), owner)
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingNumberSeriesIsAFriendlyConflictAndNothingIsSaved() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-noseries", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);

        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("number series")));
        assertThat(jdbcCount(owner, "select count(*) from purchase_order")).isZero();

        // An inactive series issues nothing either.
        String seriesId = series(owner, books.branch(), books.fy(), "PO");
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/number-series/" + seriesId)
                .contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"prefix\":\"PO\",\"padding\":5,\"nextValue\":1,\"active\":false}"), owner)
                .andExpect(status().isOk());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_INACTIVE"));
        assertThat(jdbcCount(owner, "select count(*) from purchase_order")).isZero();
    }

    @Test
    void issueAndCancelNeedTheCurrentVersionAndFollowTheStatusRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-status", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createOrder(owner, alpha, line(amox, "10", "12.5"));
        String url = BASE + "/" + id;

        call(post(url + "/issue"), owner).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(post(url + "/issue").header("If-Match", "\"9\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(url + "/issue").header("If-Match", "garbage"), owner).andExpect(status().isBadRequest());
        call(post(url + "/issue").header("If-Match", "\"0\""), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.issuedAt").exists()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.lines.length()").value(1));
        // Issued once: the old version no longer matches, and the right version still can't issue it again.
        call(post(url + "/issue").header("If-Match", "\"0\""), owner).andExpect(status().isConflict());
        call(post(url + "/issue").header("If-Match", "\"1\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_DRAFT"));
        call(get(BASE + "?status=ISSUED"), owner).andExpect(jsonPath("$.totalItems").value(1));

        // Cancel: reason required (1..200), version required.
        call(post(url + "/cancel").contentType(JSON).content("{\"reason\":\"Wrong supplier\"}"), owner)
                .andExpect(status().isPreconditionRequired());
        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"1\"").content("{}"), owner)
                .andExpect(status().isBadRequest());
        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"   \"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_REASON_INVALID"));
        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"1\"")
                .content("{\"reason\":\"" + "x".repeat(201) + "\"}"), owner).andExpect(status().isBadRequest());
        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"Wrong supplier\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"1\"")
                .content("{\"reason\":\"  Wrong supplier  \"}"), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\"")).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Wrong supplier"))
                .andExpect(jsonPath("$.cancelledAt").exists()).andExpect(jsonPath("$.issuedAt").exists());
        // A cancelled order is final: not cancellable again, not issuable, still readable.
        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"2\"").content("{\"reason\":\"again\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_CANCELLABLE"));
        call(post(url + "/issue").header("If-Match", "\"2\""), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_DRAFT"));
        call(get(url), owner).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));

        // A draft can be cancelled without ever being issued (issuedAt stays empty).
        String draft = createOrder(owner, alpha, line(amox, "1", "1"));
        call(post(BASE + "/" + draft + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"Not needed\"}"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.issuedAt").doesNotExist());
        call(post(BASE + "/" + UUID.randomUUID() + "/issue").header("If-Match", "\"0\""), owner)
                .andExpect(status().isNotFound());

        // Three orders created, one issued, two cancelled: create + issue + cancel + create + cancel = 5 entries.
        assertThat(auditCount(owner)).isEqualTo(5);
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'PURCHASE_ORDER' "
                + "and action = 'UPDATE' and after::text like '%CANCELLED%'")).isEqualTo(2);
    }

    @Test
    void aDraftCanBeChangedAndNothingElseCan() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-edit", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        String id = createOrder(owner, alpha, line(amox, "10", "12.5"));
        String url = BASE + "/" + id;
        String changed = body(beta, null, null, "Call first", line(cetri, "2.5", "3.3333"), line(amox, "4", "12"));

        call(put(url).contentType(JSON).content(changed), owner).andExpect(status().isPreconditionRequired());
        call(put(url).contentType(JSON).header("If-Match", "\"9\"").content(changed), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(url).contentType(JSON).header("If-Match", "\"0\"")
                .content(body(beta, null, null, null, line(cetri, "0", "1"))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_QTY_INVALID"));
        call(put(url).contentType(JSON).header("If-Match", "\"0\"").content(changed), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.supplier.name").value("Beta Pharma"))
                .andExpect(jsonPath("$.notes").value("Call first"))
                .andExpect(jsonPath("$.subtotal").value("56.3333"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].itemName").value("Cetirizine 10"))
                .andExpect(jsonPath("$.lines[0].amount").value("8.3333"));
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'PURCHASE_ORDER' "
                + "and action = 'UPDATE' and before::text like '%125.0000%' and after::text like '%56.3333%'"))
                .isEqualTo(1);

        // Issued: neither the service nor the database lets its content change.
        call(post(url + "/issue").header("If-Match", "\"1\""), owner).andExpect(status().isOk());
        call(put(url).contentType(JSON).header("If-Match", "\"2\"").content(changed), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_DRAFT"));
        assertRejected(owner, "delete from purchase_order_line where order_id = ?", UUID.fromString(id));
    }

    @Test
    void everyValidationRuleIsEnforced() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-rules", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID dormant = party(owner, "SUPPLIER", "Dormant Supplies", false);
        UUID customer = party(owner, "CUSTOMER", "Synthetic Customer", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        UUID zinc = item(owner, "Zinc 20", true);
        UUID ibu = item(owner, "Ibuprofen 400", true);
        UUID old = item(owner, "Old Syrup", false);
        UUID gone = item(owner, "Discontinued Tonic", true);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update item set discontinued_at = current_date, discontinued_reason = 'No longer made' where id = ?",
                gone));
        String ok = line(amox, "1", "1");

        // Bean Validation (400 COMMON_VALIDATION_FAILED with the field), then the service rules.
        for (String bad : new String[] { "-1", "1.0001", "100000", "abc", "", "1,5", "1e3" }) {
            call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, bad, "1"))), owner)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].qty"));
        }
        // Zero passes the pattern, so the service refuses it (same field, its own code).
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "0", "1"))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_QTY_INVALID"))
                .andExpect(jsonPath("$.field").value("lines[0].qty"));
        for (String bad : new String[] { "-1", "1.00001", "1000000", "abc", "" }) {
            call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", bad))), owner)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].rate"));
        }
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "0"))), owner)
                .andExpect(status().isCreated()); // a zero rate is allowed (rate not agreed yet)
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null)), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content("{\"lines\":[" + ok + "]}"), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, "n".repeat(501), ok)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("notes"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, "   ", ok)), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.notes").doesNotExist()); // blank note is not stored
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, "n".repeat(500), ok)), owner)
                .andExpect(status().isCreated());

        // Lines: a medicine once per order (error on the second line), the limit is the configured 3.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, ok, line(amox, "2", "2"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_DUPLICATE_ITEM"))
                .andExpect(jsonPath("$.field").value("lines[1].itemId"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, ok, line(cetri, "1", "1"),
                line(zinc, "1", "1"), line(ibu, "1", "1"))), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_TOO_MANY_LINES"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, ok, line(cetri, "1", "1"),
                line(zinc, "1", "1"))), owner).andExpect(status().isCreated());

        // Medicines: unknown 404, inactive and discontinued 422, each naming the line.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, ok,
                line(UUID.randomUUID(), "1", "1"))), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_ITEM_NOT_FOUND"))
                .andExpect(jsonPath("$.field").value("lines[1].itemId"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, ok, line(old, "1", "1"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_ITEM_INACTIVE"))
                .andExpect(jsonPath("$.field").value("lines[1].itemId"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(gone, "1", "1"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_DISCONTINUED"));

        // Suppliers: unknown and a customer are 404, inactive 422.
        call(post(BASE).contentType(JSON).content(body(UUID.randomUUID(), null, null, null, ok)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(customer, null, null, null, ok)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(dormant, null, null, null, ok)), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_SUPPLIER_INACTIVE"));

        // Expected date: today is fine, yesterday is not.
        call(post(BASE).contentType(JSON).content(body(alpha, null, LocalDate.now(clock).toString(), null, ok)), owner)
                .andExpect(status().isCreated());
        call(post(BASE).contentType(JSON).content(body(alpha, null, LocalDate.now(clock).minusDays(1).toString(), null, ok)),
                owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_EXPECTED_DATE_INVALID"));
        call(post(BASE).contentType(JSON).content("{\"supplierId\":\"%s\",\"expectedDate\":\"31-12-2026\",\"lines\":[%s]}"
                .formatted(alpha, ok)), owner).andExpect(status().isBadRequest());

        // Refused creates took no number: the successes above are the only orders and are numbered 1..n without a gap.
        Integer orders = jdbcCount(owner, "select count(*) from purchase_order");
        Integer max = jdbcCount(owner, "select max(substring(doc_no from '[0-9]+$')::int) from purchase_order");
        assertThat(max).isEqualTo(orders);
    }

    @Test
    void issuingAnOrderWhoseSupplierWentInactiveIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-dormant", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createOrder(owner, alpha, line(amox, "1", "1"));
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update party set is_active = false where id = ?", alpha));
        call(post(BASE + "/" + id + "/issue").header("If-Match", "\"0\""), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_SUPPLIER_INACTIVE"));
        // Cancelling still works: a person must be able to clean up.
        call(post(BASE + "/" + id + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"Supplier closed\"}"), owner).andExpect(status().isOk());
    }

    @Test
    void branchesComeFromTheBranchesThePersonWorksAt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-branch", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books.company(), "Second shop", "SEC");
        series(owner, books.branch(), books.fy(), "PO");
        series(owner, second, books.fy(), "POS");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String json = line(amox, "1", "1");

        // The owner works at every branch: with two, one must be chosen.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, json)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_BRANCH_REQUIRED"));
        call(post(BASE).contentType(JSON).content(body(alpha, second.toString(), null, null, json)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.branchName").value("Second shop"))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("POS/")));
        call(post(BASE).contentType(JSON).content(body(alpha, books.branch().toString(), null, null, json)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("PO/")))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00001"))); // own series per branch
        call(post(BASE).contentType(JSON).content(body(alpha, UUID.randomUUID().toString(), null, null, json)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_BRANCH_INVALID"));
        call(get(BASE + "/options"), owner).andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.branches[0].headOffice").value(true));

        // A manager at the main shop only: that is the default; the other branch is refused; the list shows both.
        String manager = staff(owner, "INVENTORY_MANAGER", books.branch());
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content(body(alpha, null, null, null, json))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.branchName").value("Main shop"));
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content(body(alpha, second.toString(), null, null, json))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_BRANCH_INVALID"));
        mvc.perform(get(BASE + "/options").header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(1));
        mvc.perform(get(BASE).header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3));
        // Not assigned to any branch: cannot raise an order.
        String nowhere = staff(owner, "INVENTORY_MANAGER");
        mvc.perform(post(BASE).header("Authorization", nowhere).contentType(JSON)
                .content(body(alpha, null, null, null, json))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NO_BRANCH"));
    }

    @Test
    void noFinancialYearForTodayIsAFriendlyRefusal() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-nofy", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update financial_year set start_date = current_date - 400, end_date = current_date - 40, "
                        + "books_start_date = current_date - 400 where id = ?", books.fy()));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NO_FINANCIAL_YEAR"));
    }

    @Test
    void theDatabaseHoldsTheInvariantsEvenWhenTheServiceIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-db", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createOrder(owner, alpha, line(amox, "10", "12.5"));
        UUID order = UUID.fromString(id);
        Timestamp now = Timestamp.from(Instant.now());

        // Status and its timestamps must agree; a cancelled order needs a reason; a draft has no issue time.
        assertRejected(owner, "update purchase_order set status = 'SHIPPED' where id = ?", order);
        assertRejected(owner, "update purchase_order set status = 'CANCELLED' where id = ?", order);
        assertRejected(owner, "update purchase_order set status = 'ISSUED' where id = ?", order);
        assertRejected(owner, "update purchase_order set issued_at = now() where id = ?", order);
        assertRejected(owner, "update purchase_order set cancel_reason = 'x' where id = ?", order);
        assertRejected(owner, "update purchase_order set status = 'CANCELLED', cancelled_at = now(), cancel_reason = '   ' "
                + "where id = ?", order);
        assertRejected(owner, "update purchase_order set expected_date = doc_date - 1 where id = ?", order);
        assertRejected(owner, "update purchase_order set subtotal = -1 where id = ?", order);
        assertRejected(owner, "update purchase_order set notes = '   ' where id = ?", order);
        assertRejected(owner, "update purchase_order set doc_no = '' where id = ?", order);
        // Lines: qty > 0 and bounded, rate >= 0 and bounded, amount = round(qty x rate, 4), one row per item and line no.
        assertRejected(owner, "update purchase_order_line set qty = 0 where order_id = ?", order);
        assertRejected(owner, "update purchase_order_line set qty = 100000, amount = round(100000 * rate, 4) "
                + "where order_id = ?", order);
        assertRejected(owner, "update purchase_order_line set rate = -1, amount = 0 where order_id = ?", order);
        assertRejected(owner, "update purchase_order_line set amount = amount + 0.0001 where order_id = ?", order);
        assertRejected(owner, "update purchase_order_line set line_no = 0 where order_id = ?", order);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into purchase_order_line (id, tenant_id, order_id, line_no, item_id, qty, rate, amount,
                                                 created_at, updated_at)
                values (?, ?, ?, 2, ?, 1, 1, 1, ?, ?)""", Uuids.v7(), owner.tenantId(), order, amox, now, now)))
                .isInstanceOf(DataIntegrityViolationException.class); // the same medicine twice
        // A line can't point at another tenant's order (composite foreign key).
        SignedUp other = CrossTenantSupport.signUp(mvc, "po-db-other", "items-terms");
        UUID foreignItem = item(other, "Other item", true);
        assertThatThrownBy(() -> TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.update("""
                insert into purchase_order_line (id, tenant_id, order_id, line_no, item_id, qty, rate, amount,
                                                 created_at, updated_at)
                values (?, ?, ?, 9, ?, 1, 1, 1, ?, ?)""", Uuids.v7(), other.tenantId(), order, foreignItem, now, now)))
                .isInstanceOf(DataIntegrityViolationException.class);
        // And the order can't take a customer... no: a party of another tenant is refused by the composite key.
        UUID foreignSupplier = party(other, "SUPPLIER", "Other supplier", true);
        assertRejected(owner, "update purchase_order set party_id = '" + foreignSupplier + "' where id = ?", order);
    }

    @Test
    void anotherTenantNeverSeesOrChangesAnOrderAndTheListNeverLeaks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "po-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "po-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        series(a, booksA.branch(), booksA.fy(), "PO");
        series(b, booksB.branch(), booksB.fy(), "PO");
        UUID supplierA = party(a, "SUPPLIER", "Tenant A Supplier", true);
        UUID supplierB = party(b, "SUPPLIER", "Tenant B Supplier", true);
        UUID itemA = item(a, "Tenant A Medicine", true);
        UUID itemB = item(b, "Tenant B Medicine", true);
        String orderA = createOrder(a, supplierA, line(itemA, "5", "10"));
        String orderB = createOrder(b, supplierB, line(itemB, "5", "10"));

        // B can't read, issue or cancel A's order: the same 404 as for an id that never existed.
        call(get(BASE + "/" + orderA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_FOUND"));
        call(post(BASE + "/" + orderA + "/issue").header("If-Match", "\"0\""), b).andExpect(status().isNotFound());
        call(post(BASE + "/" + orderA + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"hostile\"}"), b).andExpect(status().isNotFound());
        call(put(BASE + "/" + orderA).contentType(JSON).header("If-Match", "\"0\"")
                .content(body(supplierB, null, null, null, line(itemB, "1", "1"))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_FOUND"));
        // The list shows only the caller's own orders, for any filter, including A's supplier id and A's number.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(orderB));
        call(get(BASE + "?supplierId=" + supplierA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(orderA));
        // B can't order from A's supplier, order A's medicine, or name A's branch.
        call(post(BASE).contentType(JSON).content(body(supplierA, null, null, null, line(itemB, "1", "1"))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplierB, null, null, null, line(itemA, "1", "1"))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_ITEM_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplierB, booksA.branch().toString(), null, null,
                line(itemB, "1", "1"))), b).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_BRANCH_INVALID"));
        // B's idempotency key can't replay A's order.
        String key = UUID.randomUUID().toString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(supplierA, null, null, null, line(itemA, "1", "1"))), a).andExpect(status().isCreated());
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(supplierB, null, null, null, line(itemB, "1", "1"))), b).andExpect(status().isCreated());
        // A's order is untouched.
        call(get(BASE + "/" + orderA), a).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void permissionsViewManageAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "po-perm", "items-terms");
        Books books = books(a);
        series(a, books.branch(), books.fy(), "PO");
        UUID supplier = party(a, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(a, "Amoxicillin 250", true);
        String id = createOrder(a, supplier, line(amox, "5", "10"));
        String createJson = body(supplier, null, null, null, line(amox, "1", "1"));

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).contentType(JSON).content(createJson)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + id + "/issue").header("If-Match", "\"0\"")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + id + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"x\"}")).andExpect(status().isUnauthorized());

        // OWNER, BRANCH_MANAGER and INVENTORY_MANAGER (PAGES.md: OW BM IM) can view and manage.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(createJson))
                    .andExpect(status().isCreated());
        }
        // Everyone else is refused, on every endpoint.
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT", "PHARMACIST" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(createJson))
                    .andExpect(status().isForbidden());
            mvc.perform(put(BASE + "/" + id).header("Authorization", bearer).contentType(JSON)
                    .header("If-Match", "\"0\"").content(createJson)).andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + id + "/issue").header("Authorization", bearer).header("If-Match", "\"0\""))
                    .andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", bearer).contentType(JSON)
                    .header("If-Match", "\"0\"").content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        }
        // The refused calls changed nothing.
        call(get(BASE + "/" + id), a).andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.version").value(0));
        // A role that may only view can't manage: the owner trims a custom permission set. Checked at the service
        // level by PurchaseOrderServiceTest; here the default seed gives view and manage to the same three roles.
    }

    // ---------------------------------------------------------------- helpers

    @Test
    void anIssuedOrderIsEmailedToTheSupplierAndEveryAttemptIsKept() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "po-mail", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "po-mail-two", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "PO");
        UUID supplier = party(owner, "SUPPLIER", "Mail Distributors", true);
        String id = createOrder(owner, supplier, line(item(owner, "Amoxicillin 250", true), "10", "12.5"));
        org.mockito.Mockito.when(emailSender.enabled()).thenReturn(true);

        call(post(BASE + "/" + id + "/email"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NOT_ISSUED"));
        call(post(BASE + "/" + id + "/issue").header("If-Match", "\"0\""), owner).andExpect(status().isOk());
        call(post(BASE + "/" + id + "/email"), owner).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_NO_EMAIL"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into party_contact (id, tenant_id, party_id, contact_type, person, email, mobile, created_at, updated_at)
                values (?, ?, ?, 'PRIMARY', 'Orders desk', 'orders@supplier.test', '9876543210', now(), now())""",
                Uuids.v7(), owner.tenantId(), supplier));

        // The mail server says no: an error, and the attempt is on record.
        call(post(BASE + "/" + id + "/email"), owner).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PURCHASE_ORDER_EMAIL_FAILED"));
        org.mockito.Mockito.when(emailSender.trySend(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        call(post(BASE + "/" + id + "/email"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplierEmail").value("orders@supplier.test"))
                .andExpect(jsonPath("$.sent.length()").value(2)).andExpect(jsonPath("$.sent[0].status").value("SENT"))
                .andExpect(jsonPath("$.sent[1].status").value("FAILED"));
        var mail = org.mockito.ArgumentCaptor.forClass(EmailSender.OutgoingEmail.class);
        org.mockito.Mockito.verify(emailSender, org.mockito.Mockito.atLeastOnce()).trySend(mail.capture());
        org.assertj.core.api.Assertions.assertThat(mail.getValue().to()).isEqualTo("orders@supplier.test");
        org.assertj.core.api.Assertions.assertThat(mail.getValue().text())
                .contains("1. Amoxicillin 250 - quantity 10, rate 12.50");

        // Another business: neither the list nor the send.
        call(get("/api/v1/purchase-orders/" + id + "/emails"), other).andExpect(status().isNotFound());
        call(post("/api/v1/purchase-orders/" + id + "/email"), other).andExpect(status().isNotFound());
        org.mockito.Mockito.when(emailSender.enabled()).thenReturn(false);
        call(post(BASE + "/" + id + "/email"), owner).andExpect(jsonPath("$.code").value("PURCHASE_ORDER_EMAIL_OFF"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String line(UUID item, String qty, String rate) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"rate\":\"%s\"}".formatted(item, qty, rate);
    }

    private static String body(UUID supplier, String branch, String expected, String notes, String... lines) {
        StringBuilder sb = new StringBuilder("{\"supplierId\":\"").append(supplier).append('"');
        if (branch != null) {
            sb.append(",\"branchId\":\"").append(branch).append('"');
        }
        if (expected != null) {
            sb.append(",\"expectedDate\":\"").append(expected).append('"');
        }
        if (notes != null) {
            sb.append(",\"notes\":\"").append(notes).append('"');
        }
        return sb.append(",\"lines\":[").append(String.join(",", lines)).append("]}").toString();
    }

    private String createOrder(SignedUp who, UUID supplier, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(supplier, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'PURCHASE_ORDER'");
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void assertRejected(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** The owner sets the series up through the real endpoint (PLT-05), like a pharmacy would. */
    private String series(SignedUp owner, UUID branch, UUID fy, String prefix) throws Exception {
        String res = call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"PO\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
                        .formatted(branch, fy, prefix)), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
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
            // A two-year span around today so the test does not depend on the date it runs.
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID branch(SignedUp who, UUID company, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, name, code));
        return id;
    }

    private UUID party(SignedUp who, String type, String name, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?)""", id, who.tenantId(), type, name, active, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), name, active));
        return id;
    }

    /** A staff account with the role, working at the given branches (none: at no branch). Returns its bearer. */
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
