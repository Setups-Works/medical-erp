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

import org.hamcrest.Matchers;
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
 * Goods received notes (/purchase/grn, PUR-03) on PostgreSQL 17: create with a number from the series, list / filter /
 * detail, cancel, versions, every validation, the database CHECKs, branch rules, idempotency, audit, permissions and
 * another tenant's data. A GRN never touches stock. The line limit is set to 3 here to test the configuration.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.purchase.grn.max-lines=3"
})
@AutoConfigureMockMvc
class GoodsReceiptIntegrationTest {

    private static final String BASE = "/api/v1/goods-receipts";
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

    private String future() {
        return LocalDate.now(clock).plusYears(2).toString();
    }

    @Test
    void createListFilterAndDetailWithConsecutiveNumbersAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-main", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        String mfg = LocalDate.now(clock).minusMonths(3).toString();

        String first = call(post(BASE).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body(alpha, null, "CH-101", LocalDate.now(clock).toString(), "Cold chain ok",
                        line(amox, "B-101", mfg, future(), "125.5", "10", "1", "2", null, "3", "box dented"),
                        line(cetri, "C-7", null, future(), "30", "2.5", null, null, "1", null, null))), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.docNo").value(Matchers.matchesPattern("GRN/\\d\\d-\\d\\d/00001")))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.docDate").value(LocalDate.now(clock).toString()))
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.challanNo").value("CH-101"))
                .andExpect(jsonPath("$.challanDate").value(LocalDate.now(clock).toString()))
                .andExpect(jsonPath("$.notes").value("Cold chain ok"))
                .andExpect(jsonPath("$.receivedQty").value("12.500"))
                .andExpect(jsonPath("$.damagedQty").value("3.000"))
                .andExpect(jsonPath("$.cancelledAt").doesNotExist())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("B-101"))
                .andExpect(jsonPath("$.lines[0].mfgDate").value(mfg))
                .andExpect(jsonPath("$.lines[0].expiryDate").value(future()))
                .andExpect(jsonPath("$.lines[0].expired").value(false))
                .andExpect(jsonPath("$.lines[0].mrp").value("125.5000"))
                .andExpect(jsonPath("$.lines[0].receivedQty").value("10.000"))
                .andExpect(jsonPath("$.lines[0].freeQty").value("1.000"))
                .andExpect(jsonPath("$.lines[0].shortQty").value("2.000"))
                .andExpect(jsonPath("$.lines[0].excessQty").value("0.000"))
                .andExpect(jsonPath("$.lines[0].damagedQty").value("3.000"))
                .andExpect(jsonPath("$.lines[0].notes").value("box dented"))
                .andExpect(jsonPath("$.lines[1].excessQty").value("1.000"))
                .andExpect(jsonPath("$.lines[1].mfgDate").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");
        String secondResponse = call(post(BASE).contentType(JSON)
                .content(body(beta, null, null, null, null,
                        line(amox, "B-9", null, future(), "1", "0", "5", null, null, null, null))), owner)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(Matchers.endsWith("/00002")))
                .andExpect(jsonPath("$.challanNo").doesNotExist())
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
                .andExpect(jsonPath("$.items[0].receivedQty").value("0.000"))
                .andExpect(jsonPath("$.items[1].id").value(firstId))
                .andExpect(jsonPath("$.items[1].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].challanNo").value("CH-101"))
                .andExpect(jsonPath("$.items[1].receivedQty").value("12.500"))
                .andExpect(jsonPath("$.items[1].damagedQty").value("3.000"))
                .andExpect(jsonPath("$.items[1].version").value(0))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[1].lines").doesNotExist());
        call(get(BASE + "?supplierId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId));
        call(get(BASE + "?q=beta"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(secondId));
        call(get(BASE + "?q=00002"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(secondId));
        call(get(BASE + "?q=ch-101"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId));
        call(get(BASE + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // a wildcard is not a wildcard
        call(get(BASE + "?status=DRAFT"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=cancelled"), owner).andExpect(jsonPath("$.totalItems").value(0));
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
        call(get(BASE + "?status=POSTED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_STATUS_INVALID"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?from=notadate"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOT_FOUND"));

        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(1)).andExpect(jsonPath("$.branches[0].code").value("MAIN"))
                .andExpect(jsonPath("$.maxLines").value(3)).andExpect(jsonPath("$.notesMaxLength").value(500))
                .andExpect(jsonPath("$.lineNotesMaxLength").value(200)).andExpect(jsonPath("$.challanNoMaxLength").value(40))
                .andExpect(jsonPath("$.batchNoMaxLength").value(30)).andExpect(jsonPath("$.reasonMaxLength").value(200))
                .andExpect(jsonPath("$.statuses[*]").value(Matchers.contains("DRAFT", "CANCELLED")));

        assertThat(auditCount(owner)).isEqualTo(2);
        assertThat(jdbcCount(owner, "select count(distinct doc_no) from goods_receipt")).isEqualTo(2);
        // A GRN is a record only: no stock tables are written (there are none) and nothing else changed.
        assertThat(jdbcCount(owner, "select count(*) from goods_receipt_line")).isEqualTo(3);
    }

    @Test
    void anAlreadyExpiredBatchIsRecordedAndFlagged() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-expired", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String yesterday = LocalDate.now(clock).minusDays(1).toString();
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "OLD-1", null, yesterday, "10", "4", null, null, null, null, null),
                line(amox, "OLD-2", null, LocalDate.now(clock).toString(), "10", "4", null, null, null, null, null))), owner)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].expired").value(true))
                .andExpect(jsonPath("$.lines[1].expired").value(false)); // the expiry day itself is still good
    }

    @Test
    void idempotencyKeyReturnsTheFirstNoteAndAnotherSupplierOrLineCountIsAMismatch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-idem", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String key = UUID.randomUUID().toString();
        String json = body(alpha, null, null, null, null, line(amox, "B1", null, future(), "10", "5", null, null, null, null, null));

        String created = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value((String) JsonPath.read(created, "$.id")))
                .andExpect(jsonPath("$.docNo").value((String) JsonPath.read(created, "$.docNo")));
        assertThat(jdbcCount(owner, "select count(*) from goods_receipt")).isEqualTo(1);
        // The replay did not burn a number: the next new note is 00002.
        call(post(BASE).contentType(JSON).content(json), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(Matchers.endsWith("/00002")));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key)
                .content(body(beta, null, null, null, null,
                        line(amox, "B1", null, future(), "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        call(post(BASE).contentType(JSON).header("Idempotency-Key", "not-a-uuid").content(json), owner)
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingNumberSeriesIsAFriendlyConflictAndNothingIsSaved() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-noseries", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String json = body(alpha, null, null, null, null, line(amox, "B1", null, future(), "10", "5", null, null, null, null, null));

        call(post(BASE).contentType(JSON).content(json), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        assertThat(jdbcCount(owner, "select count(*) from goods_receipt")).isZero();

        String seriesId = series(owner, books.branch(), books.fy(), "GRN");
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/number-series/" + seriesId)
                .contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"prefix\":\"GRN\",\"padding\":5,\"nextValue\":1,\"active\":false}"), owner)
                .andExpect(status().isOk());
        call(post(BASE).contentType(JSON).content(json), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_INACTIVE"));
        assertThat(jdbcCount(owner, "select count(*) from goods_receipt")).isZero();
    }

    @Test
    void aDraftNoteCanBeChangedUnderItsVersionAndACancelledOneCannot() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-edit", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "grn-edit-two", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createReceipt(owner, alpha, line(amox, "B1", null, future(), "10", "5", null, null, null, null, null));
        String url = "/api/v1/goods-receipts/" + id;
        String no = JsonPath.read(call(get(url), owner).andReturn().getResponse().getContentAsString(), "$.docNo");
        String change = body(beta, null, "CH-9", null, "Counted again",
                line(amox, "B2", null, future(), "11", "4", null, null, null, "1", null),
                line(amox, "B3", null, future(), "12", "2", null, null, null, null, null));

        call(put(url).contentType(JSON).content(change), owner).andExpect(status().isPreconditionRequired());
        call(put(url).header("If-Match", "\"4\"").contentType(JSON).content(change), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(url).header("If-Match", "\"0\"").contentType(JSON).content(change), other)
                .andExpect(status().isNotFound());
        call(put(url).header("If-Match", "\"0\"").contentType(JSON).content(body(beta, null, null, null, null,
                line(amox, "B2", null, future(), "11", "1", null, null, null, "2", null))), owner)
                .andExpect(status().isUnprocessableEntity());
        call(put(url).header("If-Match", "\"0\"").contentType(JSON).content(change), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.docNo").value(no)).andExpect(jsonPath("$.supplier.name").value("Beta Pharma"))
                .andExpect(jsonPath("$.challanNo").value("CH-9")).andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].batchNo").value("B2")).andExpect(jsonPath("$.receivedQty").value("6.000"));
        assertThat(auditCount(owner)).isEqualTo(2);
        assertThat(jdbcCount(owner, "select count(*) from inventory_movement")).isZero();

        call(post(url + "/cancel").contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"Twice\"}"), owner)
                .andExpect(status().isOk());
        call(put(url).header("If-Match", "\"2\"").contentType(JSON).content(change), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOT_EDITABLE"));
    }

    @Test
    void cancelNeedsTheCurrentVersionAndAReasonAndIsFinal() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-cancel", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createReceipt(owner, alpha, line(amox, "B1", null, future(), "10", "5", null, null, null, null, null));
        String url = BASE + "/" + id + "/cancel";

        call(post(url).contentType(JSON).content("{\"reason\":\"Wrong supplier\"}"), owner)
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(post(url).contentType(JSON).header("If-Match", "garbage").content("{\"reason\":\"x\"}"), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(JSON).header("If-Match", "\"0\"").content("{}"), owner)
                .andExpect(status().isBadRequest());
        call(post(url).contentType(JSON).header("If-Match", "\"0\"").content("{\"reason\":\"   \"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_REASON_INVALID"));
        call(post(url).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"" + "x".repeat(201) + "\"}"), owner).andExpect(status().isBadRequest());
        call(post(url).contentType(JSON).header("If-Match", "\"9\"").content("{\"reason\":\"Wrong supplier\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(url).contentType(JSON).header("If-Match", "\"0\"").content("{\"reason\":\"  Wrong supplier  \"}"), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Wrong supplier"))
                .andExpect(jsonPath("$.cancelledAt").exists()).andExpect(jsonPath("$.lines.length()").value(1));
        call(post(url).contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"again\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOT_CANCELLABLE"));
        call(get(BASE + "/" + id), owner).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        call(get(BASE + "?status=CANCELLED"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(post(BASE + "/" + UUID.randomUUID() + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"x\"}"), owner).andExpect(status().isNotFound());
        // create + cancel = 2 entries; the cancel carries the status change.
        assertThat(auditCount(owner)).isEqualTo(2);
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'GOODS_RECEIPT' "
                + "and action = 'UPDATE' and after::text like '%CANCELLED%'")).isEqualTo(1);
    }

    @Test
    void everyValidationRuleIsEnforced() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-rules", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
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
        String ok = line(amox, "B1", null, future(), "10", "5", null, null, null, null, null);
        String today = LocalDate.now(clock).toString();

        // Bean Validation (400 with the field), then the service rules (400 / 422 with a code and the field).
        for (String bad : new String[] { "-1", "1.0001", "100000", "abc", "", "1,5", "1e3" }) {
            call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                    line(amox, "B1", null, future(), "10", bad, null, null, null, null, null))), owner)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].receivedQty"));
            call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                    line(amox, "B1", null, future(), "10", "5", null, bad, null, null, null))), owner)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].shortQty"));
        }
        for (String bad : new String[] { "-1", "1.00001", "1000000", "abc", "" }) {
            call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                    line(amox, "B1", null, future(), bad, "5", null, null, null, null, null))), owner)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].mrp"))
                    .andExpect(status().isBadRequest());
        }
        // Zero passes the pattern, so the service refuses it (same field, its own code).
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "0", "5", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_MRP_INVALID"))
                .andExpect(jsonPath("$.field").value("lines[0].mrp"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null)), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content("{\"lines\":[" + ok + "]}"), owner).andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, "n".repeat(501), ok)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("notes"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, "c".repeat(41), null, null, ok)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("challanNo"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, "c".repeat(40), null, "   ", ok)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.notes").doesNotExist()); // blank note is not stored
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, LocalDate.now(clock).plusDays(1).toString(), null, ok)),
                owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_CHALLAN_DATE_INVALID"));
        call(post(BASE).contentType(JSON).content("{\"supplierId\":\"%s\",\"challanDate\":\"31-12-2026\",\"lines\":[%s]}"
                .formatted(alpha, ok)), owner).andExpect(status().isBadRequest());

        // Batch number: required, 1..30.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "   ", null, future(), "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_BATCH_INVALID"))
                .andExpect(jsonPath("$.field").value("lines[0].batchNo"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "b".repeat(31), null, future(), "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "b".repeat(30), null, future(), "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isCreated());
        // Dates: expiry required and after the manufacturing date; manufacturing not in the future.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, null, "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", LocalDate.now(clock).plusDays(1).toString(), future(), "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_MFG_IN_FUTURE"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", today, today, "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_EXPIRY_BEFORE_MFG"))
                .andExpect(jsonPath("$.field").value("lines[0].expiryDate"));

        // Quantities: something must arrive, damaged within received, short or excess not both.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "0", null, null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOTHING_RECEIVED"))
                .andExpect(jsonPath("$.field").value("lines[0].receivedQty"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "0", "4", null, null, null, null))), owner)
                .andExpect(status().isCreated()); // only free goods arrived
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "5", null, null, null, "5", null))), owner)
                .andExpect(status().isCreated()); // everything damaged is allowed
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "5", null, null, null, "5.001", null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED"))
                .andExpect(jsonPath("$.field").value("lines[0].damagedQty"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "5", null, "1", "1", null, null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_SHORT_AND_EXCESS"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "5", null, "1", null, null, "n".repeat(201)))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines[0].notes"));

        // Lines: the same medicine + batch + expiry once (case ignored); a different batch is fine; limit is 3.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null, ok,
                line(amox, " b1 ", null, future(), "10", "2", null, null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_DUPLICATE_BATCH"))
                .andExpect(jsonPath("$.field").value("lines[1].batchNo"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null, ok,
                line(amox, "B2", null, future(), "10", "2", null, null, null, null, null))), owner)
                .andExpect(status().isCreated());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null, ok,
                line(cetri, "1", null, future(), "1", "1", null, null, null, null, null),
                line(zinc, "1", null, future(), "1", "1", null, null, null, null, null),
                line(ibu, "1", null, future(), "1", "1", null, null, null, null, null))), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_TOO_MANY_LINES"));

        // Medicines: unknown 404, inactive and discontinued 422, each naming the line.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null, ok,
                line(UUID.randomUUID(), "B1", null, future(), "1", "1", null, null, null, null, null))), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_ITEM_NOT_FOUND"))
                .andExpect(jsonPath("$.field").value("lines[1].itemId"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null, ok,
                line(old, "B1", null, future(), "1", "1", null, null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_ITEM_INACTIVE"))
                .andExpect(jsonPath("$.field").value("lines[1].itemId"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(gone, "B1", null, future(), "1", "1", null, null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_DISCONTINUED"));

        // Suppliers: unknown and a customer are 404, inactive 422.
        call(post(BASE).contentType(JSON).content(body(UUID.randomUUID(), null, null, null, null, ok)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(customer, null, null, null, null, ok)), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(dormant, null, null, null, null, ok)), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_SUPPLIER_INACTIVE"));

        // Refused creates took no number: the numbers of the successes run 1..n without a gap.
        Integer notes = jdbcCount(owner, "select count(*) from goods_receipt");
        Integer max = jdbcCount(owner, "select max(substring(doc_no from '[0-9]+$')::int) from goods_receipt");
        assertThat(max).isEqualTo(notes);
        assertThat(notes).isGreaterThan(3);
    }

    @Test
    void branchesComeFromTheBranchesThePersonWorksAt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-branch", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books.company(), "Second shop", "SEC");
        series(owner, books.branch(), books.fy(), "GRN");
        series(owner, second, books.fy(), "GRS");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String json = line(amox, "B1", null, future(), "10", "5", null, null, null, null, null);

        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null, json)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_BRANCH_REQUIRED"));
        call(post(BASE).contentType(JSON).content(body(alpha, second.toString(), null, null, null, json)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.branchName").value("Second shop"))
                .andExpect(jsonPath("$.docNo").value(Matchers.startsWith("GRS/")));
        call(post(BASE).contentType(JSON).content(body(alpha, books.branch().toString(), null, null, null, json)), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(Matchers.startsWith("GRN/")))
                .andExpect(jsonPath("$.docNo").value(Matchers.endsWith("/00001"))); // own series per branch
        call(post(BASE).contentType(JSON).content(body(alpha, UUID.randomUUID().toString(), null, null, null, json)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_BRANCH_INVALID"));
        call(get(BASE + "/options"), owner).andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.branches[0].headOffice").value(true));

        // A manager at the main shop only: that is the default; the other branch is refused; the list shows both.
        String manager = staff(owner, "INVENTORY_MANAGER", books.branch());
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content(body(alpha, null, null, null, null, json))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.branchName").value("Main shop"));
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content(body(alpha, second.toString(), null, null, null, json))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_BRANCH_INVALID"));
        mvc.perform(get(BASE + "/options").header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(1));
        mvc.perform(get(BASE).header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3));
        String nowhere = staff(owner, "INVENTORY_MANAGER");
        mvc.perform(post(BASE).header("Authorization", nowhere).contentType(JSON)
                .content(body(alpha, null, null, null, null, json))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NO_BRANCH"));
    }

    @Test
    void noFinancialYearForTodayIsAFriendlyRefusal() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-nofy", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update financial_year set start_date = current_date - 400, end_date = current_date - 40, "
                        + "books_start_date = current_date - 400 where id = ?", books.fy()));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, null,
                line(amox, "B1", null, future(), "10", "5", null, null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NO_FINANCIAL_YEAR"));
    }

    @Test
    void theDatabaseHoldsTheInvariantsEvenWhenTheServiceIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "grn-db", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "GRN");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createReceipt(owner, alpha, line(amox, "B1", null, future(), "10", "5", "1", null, null, "2", null));
        UUID receipt = UUID.fromString(id);
        Timestamp now = Timestamp.from(Instant.now());

        // Header: status and its timestamps must agree; reason needed when cancelled; dates and lengths bounded.
        assertRejected(owner, "update goods_receipt set status = 'POSTED' where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set status = 'CANCELLED' where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set cancelled_at = now() where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set cancel_reason = 'x' where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set status = 'CANCELLED', cancelled_at = now(), cancel_reason = '   ' "
                + "where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set supplier_challan_date = doc_date + 1 where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set supplier_challan_no = '   ' where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set notes = '   ' where id = ?", receipt);
        assertRejected(owner, "update goods_receipt set doc_no = '' where id = ?", receipt);
        // Lines: every bound and rule is a CHECK.
        assertRejected(owner, "update goods_receipt_line set batch_no = '   ' where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set batch_no = repeat('x', 31) where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set mfg_date = expiry_date where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set mrp = 0 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set mrp = 1000000 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set received_qty = -1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set received_qty = 100000 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set free_qty = -1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set short_qty = -1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set excess_qty = -1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set damaged_qty = -1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set received_qty = 0, free_qty = 0, damaged_qty = 0 "
                + "where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set damaged_qty = received_qty + 1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set short_qty = 1, excess_qty = 1 where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set notes = '   ' where receipt_id = ?", receipt);
        assertRejected(owner, "update goods_receipt_line set line_no = 0 where receipt_id = ?", receipt);
        // The same medicine + batch + expiry twice (case and spaces ignored) is a unique violation.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into goods_receipt_line (id, tenant_id, receipt_id, line_no, item_id, batch_no, expiry_date, mrp,
                                                received_qty, created_at, updated_at)
                values (?, ?, ?, 2, ?, ' b1 ', ?, 1, 1, ?, ?)""", Uuids.v7(), owner.tenantId(), receipt, amox,
                java.sql.Date.valueOf(LocalDate.now(clock).plusYears(2)), now, now)))
                .isInstanceOf(DataIntegrityViolationException.class);
        // A line can't point at another tenant's note (composite foreign key).
        SignedUp other = CrossTenantSupport.signUp(mvc, "grn-db-other", "items-terms");
        UUID foreignItem = item(other, "Other item", true);
        assertThatThrownBy(() -> TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.update("""
                insert into goods_receipt_line (id, tenant_id, receipt_id, line_no, item_id, batch_no, expiry_date, mrp,
                                                received_qty, created_at, updated_at)
                values (?, ?, ?, 9, ?, 'X', ?, 1, 1, ?, ?)""", Uuids.v7(), other.tenantId(), receipt, foreignItem,
                java.sql.Date.valueOf(LocalDate.now(clock).plusYears(2)), now, now)))
                .isInstanceOf(DataIntegrityViolationException.class);
        // And the note can't take another tenant's supplier.
        UUID foreignSupplier = party(other, "SUPPLIER", "Other supplier", true);
        assertRejected(owner, "update goods_receipt set party_id = '" + foreignSupplier + "' where id = ?", receipt);
    }

    @Test
    void anotherTenantNeverSeesOrChangesANoteAndTheListNeverLeaks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "grn-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "grn-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        series(a, booksA.branch(), booksA.fy(), "GRN");
        series(b, booksB.branch(), booksB.fy(), "GRN");
        UUID supplierA = party(a, "SUPPLIER", "Tenant A Supplier", true);
        UUID supplierB = party(b, "SUPPLIER", "Tenant B Supplier", true);
        UUID itemA = item(a, "Tenant A Medicine", true);
        UUID itemB = item(b, "Tenant B Medicine", true);
        String noteA = createReceipt(a, supplierA, line(itemA, "B1", null, future(), "10", "5", null, null, null, null, null));
        String noteB = createReceipt(b, supplierB, line(itemB, "B1", null, future(), "10", "5", null, null, null, null, null));

        // B can't read or cancel A's note: the same 404 as for an id that never existed.
        call(get(BASE + "/" + noteA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_GRN_NOT_FOUND"));
        call(post(BASE + "/" + noteA + "/cancel").contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"reason\":\"hostile\"}"), b).andExpect(status().isNotFound());
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(noteB));
        call(get(BASE + "?supplierId=" + supplierA), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(noteA));
        // B can't receive from A's supplier, receive A's medicine, or name A's branch.
        call(post(BASE).contentType(JSON).content(body(supplierA, null, null, null, null,
                line(itemB, "B1", null, future(), "1", "1", null, null, null, null, null))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplierB, null, null, null, null,
                line(itemA, "B1", null, future(), "1", "1", null, null, null, null, null))), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_ITEM_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(supplierB, booksA.branch().toString(), null, null, null,
                line(itemB, "B1", null, future(), "1", "1", null, null, null, null, null))), b)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_GRN_BRANCH_INVALID"));
        // B's idempotency key can't replay A's note.
        String key = UUID.randomUUID().toString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(supplierA, null, null, null, null,
                line(itemA, "B2", null, future(), "1", "1", null, null, null, null, null))), a).andExpect(status().isCreated());
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(supplierB, null, null, null, null,
                line(itemB, "B2", null, future(), "1", "1", null, null, null, null, null))), b).andExpect(status().isCreated());
        call(get(BASE + "/" + noteA), a).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void permissionsViewManageAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "grn-perm", "items-terms");
        Books books = books(a);
        series(a, books.branch(), books.fy(), "GRN");
        UUID supplier = party(a, "SUPPLIER", "Alpha Distributors", true);
        UUID amox = item(a, "Amoxicillin 250", true);
        String id = createReceipt(a, supplier, line(amox, "B1", null, future(), "10", "5", null, null, null, null, null));
        String createJson = body(supplier, null, null, null, null,
                line(amox, "B-NEW", null, future(), "1", "1", null, null, null, null, null));

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/options")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).contentType(JSON).content(createJson)).andExpect(status().isUnauthorized());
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
            mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", bearer).contentType(JSON)
                    .header("If-Match", "\"0\"").content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        }
        call(get(BASE + "/" + id), a).andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.version").value(0));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String q(String v) {
        return v == null ? "null" : "\"" + v + "\"";
    }

    private static String line(UUID item, String batch, String mfg, String expiry, String mrp, String received,
            String free, String shortQty, String excess, String damaged, String notes) {
        return "{\"itemId\":\"%s\",\"batchNo\":%s,\"mfgDate\":%s,\"expiryDate\":%s,\"mrp\":%s,\"receivedQty\":%s,"
                .formatted(item, q(batch), q(mfg), q(expiry), q(mrp), q(received))
                + "\"freeQty\":%s,\"shortQty\":%s,\"excessQty\":%s,\"damagedQty\":%s,\"notes\":%s}"
                .formatted(q(free), q(shortQty), q(excess), q(damaged), q(notes));
    }

    private static String body(UUID supplier, String branch, String challanNo, String challanDate, String notes,
            String... lines) {
        StringBuilder sb = new StringBuilder("{\"supplierId\":\"").append(supplier).append('"');
        if (branch != null) {
            sb.append(",\"branchId\":\"").append(branch).append('"');
        }
        if (challanNo != null) {
            sb.append(",\"challanNo\":\"").append(challanNo).append('"');
        }
        if (challanDate != null) {
            sb.append(",\"challanDate\":\"").append(challanDate).append('"');
        }
        if (notes != null) {
            sb.append(",\"notes\":\"").append(notes).append('"');
        }
        return sb.append(",\"lines\":[").append(String.join(",", lines)).append("]}").toString();
    }

    private String createReceipt(SignedUp who, UUID supplier, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(supplier, null, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'GOODS_RECEIPT'");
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
                "{\"branchId\":\"%s\",\"docType\":\"GRN\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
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
