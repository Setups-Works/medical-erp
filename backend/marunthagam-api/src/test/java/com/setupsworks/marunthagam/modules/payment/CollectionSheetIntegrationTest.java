package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Collection tagging (WHS-21) on PostgreSQL 17: bills tagged to a salesman on a numbered sheet, collections noted
 * against them, the assigned-vs-collected report, closing and cancelling, the database rules, permissions and another
 * tenant's data. A collection entry never changes what a customer owes. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CollectionSheetIntegrationTest {

    private static final String URL = "/api/v1/collection-sheets";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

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

    private record World(SignedUp owner, SupplierPaymentSupport.Books books, UUID salesman, UUID customer, UUID inv1,
            UUID inv2, UUID inv3) {
    }

    private World world(String slug) throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, slug, "items-terms");
        var support = new SupplierPaymentSupport(jdbc);
        var books = support.books(owner, false);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at)
                values (?, ?, ?, 'COL', ?, 'COL', 6, now(), now())""", Uuids.v7(), owner.tenantId(), books.branch(), books.fy()));
        UUID salesman = salesman(owner, "RAVI", "Ravi Kumar", true);
        UUID customer = support.party(owner, "CUSTOMER", "Ravi Stores");
        UUID inv1 = invoice(owner, books, customer, "INV-1", "500.00");
        UUID inv2 = invoice(owner, books, customer, "INV-2", "300.00");
        UUID inv3 = invoice(owner, books, customer, "INV-3", "100.00");
        return new World(owner, books, salesman, customer, inv1, inv2, inv3);
    }

    @Test
    void billsAreTaggedCollectionsNotedAndTheReportComparesThem() throws Exception {
        World w = world("col-main");
        SignedUp o = w.owner();
        read(o, URL + "/options").andExpect(jsonPath("$.salesmen[0].name").value("Ravi Kumar"))
                .andExpect(jsonPath("$.branches.length()").value(1)).andExpect(jsonPath("$.statuses[*]")
                        .value(Matchers.contains("OPEN", "CLOSED", "CANCELLED")));
        read(o, URL + "/open-invoices?customerId=" + w.customer()).andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].onSheet").doesNotExist());

        String key = UUID.randomUUID().toString();
        String created = send(o, post(URL).header("Idempotency-Key", key), create(w, w.inv1(), w.inv2()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(Matchers.endsWith("000001")))
                .andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.assigned").value("800.00"))
                .andExpect(jsonPath("$.collected").value("0.00")).andExpect(jsonPath("$.remaining").value("800.00"))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.salesmanName").value("Ravi Kumar"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        String line1 = JsonPath.read(created, "$.lines[0].id");
        String line2 = JsonPath.read(created, "$.lines[1].id");
        // The same key returns the same sheet and burns no number.
        send(o, post(URL).header("Idempotency-Key", key), create(w, w.inv1(), w.inv2())).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        send(o, post(URL).header("Idempotency-Key", key), create(w, w.inv1())).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        read(o, URL + "/open-invoices?customerId=" + w.customer()).andExpect(jsonPath("$.items[0].onSheet")
                .value(Matchers.endsWith("000001")));
        // A tagged bill can't go on a second open sheet.
        send(o, post(URL), create(w, w.inv1())).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_BILL_TAKEN"));

        // Notes of what the collector brought back.
        String today = SupplierPaymentSupport.TODAY.toString();
        long v = version(o, id);
        send(o, post(URL + "/" + id + "/entries").header("If-Match", "\"" + v + "\""), entry(line1, "200", today, "UPI-77", "Paid at shop"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.collected").value("200.00"))
                .andExpect(jsonPath("$.remaining").value("600.00")).andExpect(jsonPath("$.lines[0].collected").value("200.00"))
                .andExpect(jsonPath("$.lines[0].remaining").value("300.00")).andExpect(jsonPath("$.entries[0].reference").value("UPI-77"));
        // Not more than what is left on the bill, not in the future, not on a bill that is not on the sheet.
        entryRefused(o, id, line1, "300.01", today, "PAYMENT_COLLECTION_AMOUNT_EXCEEDS", 422);
        entryRefused(o, id, line1, "10", SupplierPaymentSupport.TODAY.plusDays(1).toString(), "PAYMENT_COLLECTION_DATE_INVALID", 422);
        entryRefused(o, id, line1, "10", SupplierPaymentSupport.TODAY.minusDays(30).toString(), "PAYMENT_COLLECTION_DATE_INVALID", 422);
        entryRefused(o, id, UUID.randomUUID().toString(), "10", today, "PAYMENT_COLLECTION_LINE_NOT_FOUND", 404);
        send(o, post(URL + "/" + id + "/entries").header("If-Match", "\"" + version(o, id) + "\""), entry(line1, "0", today, null, null))
                .andExpect(status().isBadRequest());
        send(o, post(URL + "/" + id + "/entries").header("If-Match", "\"" + version(o, id) + "\""), entry(line1, "1.23456", today, null, null))
                .andExpect(status().isBadRequest());
        send(o, post(URL + "/" + id + "/entries"), entry(line1, "10", today, null, null)).andExpect(status().isPreconditionRequired());
        send(o, post(URL + "/" + id + "/entries").header("If-Match", "\"999\""), entry(line1, "10", today, null, null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        send(o, post(URL + "/" + id + "/entries").header("If-Match", "\"" + version(o, id) + "\""), entry(line2, "300", today, null, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.collected").value("500.00"));

        // A collection never changes what the customer owes: the receipt does that.
        read(o, "/api/v1/customers/" + w.customer() + "/outstanding").andExpect(jsonPath("$.totals.outstanding").value("900.0000"));

        // Assigned vs collected.
        read(o, URL + "/report").andExpect(jsonPath("$.rows.length()").value(1)).andExpect(jsonPath("$.rows[0].assigned").value("800.00"))
                .andExpect(jsonPath("$.rows[0].collected").value("500.00")).andExpect(jsonPath("$.rows[0].remaining").value("300.00"))
                .andExpect(jsonPath("$.rows[0].percent").value(62)).andExpect(jsonPath("$.percent").value(62))
                .andExpect(jsonPath("$.rows[0].bills").value(2));
        read(o, URL + "/report?salesmanId=" + UUID.randomUUID()).andExpect(jsonPath("$.rows").isEmpty());
        mvc.perform(get(URL + "/report?from=2026-05-02&to=2026-05-01").header("Authorization", o.bearer()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_DATE_RANGE_INVALID"));

        // Removing a noted collection, and bills with collections stay.
        String entryId = JsonPath.read(read(o, URL + "/" + id).andReturn().getResponse().getContentAsString(), "$.entries[1].id");
        mvc.perform(delete(URL + "/" + id + "/entries/" + entryId).header("Authorization", o.bearer())
                .header("If-Match", "\"" + version(o, id) + "\"")).andExpect(status().isOk()).andExpect(jsonPath("$.collected").value("200.00"));
        mvc.perform(delete(URL + "/" + id + "/bills/" + line1).header("Authorization", o.bearer())
                .header("If-Match", "\"" + version(o, id) + "\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_LINE_HAS_ENTRIES"));
        // A sheet with collections can be closed but not cancelled.
        send(o, post(URL + "/" + id + "/cancel").header("If-Match", "\"" + version(o, id) + "\""), "{\"reason\":\"Changed my mind\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_HAS_ENTRIES"));

        // List and filters.
        read(o, URL).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].lineCount").value(2));
        read(o, URL + "?status=OPEN").andExpect(jsonPath("$.totalItems").value(1));
        read(o, URL + "?status=closed").andExpect(jsonPath("$.totalItems").value(0));
        read(o, URL + "?q=ravi").andExpect(jsonPath("$.totalItems").value(1));
        read(o, URL + "?q=%25").andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(URL + "?q=r").header("Authorization", o.bearer())).andExpect(status().isBadRequest());
        mvc.perform(get(URL + "?status=NOPE").header("Authorization", o.bearer())).andExpect(status().isBadRequest());

        // Close: the bills are free again, the sheet can't change.
        send(o, post(URL + "/" + id + "/close").header("If-Match", "\"" + version(o, id) + "\""), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        send(o, post(URL + "/" + id + "/entries").header("If-Match", "\"" + version(o, id) + "\""), entry(line1, "10", today, null, null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_NOT_OPEN"));
        send(o, post(URL).header("Idempotency-Key", UUID.randomUUID().toString()), create(w, w.inv1())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(Matchers.endsWith("000002")));
        assertThat(count(o, "select count(*) from audit_log where entity_type = 'COLLECTION_SHEET'")).isGreaterThanOrEqualTo(6);
    }

    @Test
    void cancellingFreesTheBillsAndEveryInputIsChecked() throws Exception {
        World w = world("col-rules");
        SignedUp o = w.owner();
        String id = JsonPath.read(send(o, post(URL), create(w, w.inv3())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        String line = JsonPath.read(read(o, URL + "/" + id).andReturn().getResponse().getContentAsString(), "$.lines[0].id");

        // Add a second bill, then take it off; the last bill can't be removed.
        send(o, post(URL + "/" + id + "/bills").header("If-Match", "\"" + version(o, id) + "\""),
                "{\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}".formatted(w.customer(), w.inv2()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.assigned").value("400.00"));
        send(o, post(URL + "/" + id + "/bills").header("If-Match", "\"" + version(o, id) + "\""),
                "{\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}".formatted(w.customer(), w.inv2()))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_DUPLICATE_BILL"));
        String second = JsonPath.read(read(o, URL + "/" + id).andReturn().getResponse().getContentAsString(), "$.lines[1].id");
        mvc.perform(delete(URL + "/" + id + "/bills/" + second).header("Authorization", o.bearer())
                .header("If-Match", "\"" + version(o, id) + "\"")).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(1));
        mvc.perform(delete(URL + "/" + id + "/bills/" + line).header("Authorization", o.bearer())
                .header("If-Match", "\"" + version(o, id) + "\"")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_LAST_LINE"));

        // Cancel needs a reason; then the bill is free for another sheet.
        send(o, post(URL + "/" + id + "/cancel").header("If-Match", "\"" + version(o, id) + "\""), "{\"reason\":\" \"}")
                .andExpect(status().isBadRequest());
        send(o, post(URL + "/" + id + "/cancel").header("If-Match", "\"" + version(o, id) + "\""), "{\"reason\":\"Wrong round\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancelReason").value("Wrong round"));
        send(o, post(URL), create(w, w.inv3())).andExpect(status().isCreated());

        // Inputs: no bills, a bill that is not open, an unknown / inactive salesman, a long note, an unknown customer.
        send(o, post(URL), "{\"salesmanId\":\"%s\",\"invoices\":[]}".formatted(w.salesman())).andExpect(status().isBadRequest());
        send(o, post(URL), "{\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}".formatted(w.customer(), w.inv1()))
                .andExpect(status().isBadRequest());
        send(o, post(URL), create(w, UUID.randomUUID())).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_BILL_NOT_OPEN"));
        send(o, post(URL), "{\"salesmanId\":\"%s\",\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}".formatted(
                UUID.randomUUID(), w.customer(), w.inv1())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_SALESMAN_NOT_FOUND"));
        UUID retired = salesman(o, "OLD", "Retired Rep", false);
        send(o, post(URL), "{\"salesmanId\":\"%s\",\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}".formatted(
                retired, w.customer(), w.inv1())).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_SALESMAN_INACTIVE"));
        send(o, post(URL), "{\"salesmanId\":\"%s\",\"notes\":\"%s\",\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}"
                .formatted(w.salesman(), "x".repeat(301), w.customer(), w.inv1())).andExpect(status().isBadRequest());
        send(o, post(URL), "{\"salesmanId\":\"%s\",\"invoices\":[{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}]}".formatted(
                w.salesman(), UUID.randomUUID(), w.inv1())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_COLLECTION_CUSTOMER_NOT_FOUND"));
        read(o, URL + "/" + UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void aMissingNumberSeriesIsAFriendlyConflictAndTheDatabaseKeepsABillOnOneOpenSheet() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "col-db", "items-terms");
        var support = new SupplierPaymentSupport(jdbc);
        var books = support.books(o, false);
        UUID salesman = salesman(o, "RAVI", "Ravi Kumar", true);
        UUID customer = support.party(o, "CUSTOMER", "Ravi Stores");
        UUID inv = invoice(o, books, customer, "INV-1", "500.00");
        World w = new World(o, books, salesman, customer, inv, inv, inv);
        send(o, post(URL), create(w, inv)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_NUMBER_SERIES_MISSING"));
        assertThat(count(o, "select count(*) from collection_sheet")).isZero();

        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at)
                values (?, ?, ?, 'COL', ?, 'COL', 6, now(), now())""", Uuids.v7(), o.tenantId(), books.branch(), books.fy()));
        String id = JsonPath.read(send(o, post(URL), create(w, inv)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id");
        // Straight into the table: a second open sheet for the same bill is refused by the unique index.
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            UUID other = Uuids.v7();
            jdbc.update("""
                    insert into collection_sheet (id, tenant_id, branch_id, fy_id, doc_no, sheet_date, salesman_id, status,
                                                  created_at, updated_at)
                    values (?, ?, ?, ?, 'COL/X/1', current_date, ?, 'OPEN', now(), now())""", other, o.tenantId(),
                    books.branch(), books.fy(), salesman);
            return jdbc.update("""
                    insert into collection_sheet_line (id, tenant_id, sheet_id, line_no, customer_id, invoice_id, invoice_no,
                        invoice_date, assigned_amount, created_at, updated_at)
                    values (?, ?, ?, 1, ?, ?, 'INV-1', current_date, 10, now(), now())""", Uuids.v7(), o.tenantId(), other,
                    customer, inv);
        })).isInstanceOf(DataIntegrityViolationException.class);
        // An amount of 0 and a closed sheet without a closing time are refused too.
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("""
                insert into collection_entry (id, tenant_id, sheet_id, line_id, amount, collected_on, recorded_by, created_at, updated_at)
                values (?, ?, ?, (select id from collection_sheet_line where sheet_id = ?::uuid limit 1), 0, current_date, ?, now(), now())""",
                Uuids.v7(), o.tenantId(), UUID.fromString(id), id, o.userId()))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update(
                "update collection_sheet set status = 'CLOSED' where id = ?::uuid", id))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void permissionsAndAnotherTenantsData() throws Exception {
        World w = world("col-a");
        SignedUp a = w.owner();
        SignedUp b = CrossTenantSupport.signUp(mvc, "col-b", "items-terms");
        String id = JsonPath.read(send(a, post(URL), create(w, w.inv1())).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id");
        String line = JsonPath.read(read(a, URL + "/" + id).andReturn().getResponse().getContentAsString(), "$.lines[0].id");

        // A pharmacist holds neither permission.
        String clerk = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a, "PHARMACIST");
        mvc.perform(get(URL).header("Authorization", clerk)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/" + id).header("Authorization", clerk)).andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", clerk).contentType(JSON).content(create(w, w.inv2()))).andExpect(status().isForbidden());
        // An accountant may work with sheets.
        String accountant = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a, "ACCOUNTANT");
        mvc.perform(get(URL + "/" + id).header("Authorization", accountant)).andExpect(status().isOk());

        // Another business sees none of it, can't tag these bills or this salesman, and can't change the sheet.
        read(b, URL).andExpect(jsonPath("$.items").isEmpty());
        read(b, URL + "/" + id).andExpect(status().isNotFound());
        read(b, URL + "/open-invoices?customerId=" + w.customer()).andExpect(status().isNotFound());
        read(b, URL + "/report").andExpect(jsonPath("$.rows").isEmpty());
        send(b, post(URL), create(w, w.inv1())).andExpect(status().isNotFound());
        send(b, post(URL + "/" + id + "/entries").header("If-Match", "\"0\""),
                entry(line, "10", SupplierPaymentSupport.TODAY.toString(), null, null)).andExpect(status().isNotFound());
        send(b, post(URL + "/" + id + "/close").header("If-Match", "\"0\""), null).andExpect(status().isNotFound());
        send(b, post(URL + "/" + id + "/cancel").header("If-Match", "\"0\""), "{\"reason\":\"x\"}").andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions read(SignedUp who, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", who.bearer()));
    }

    private ResultActions send(SignedUp who, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String body)
            throws Exception {
        req.header("Authorization", who.bearer());
        if (body != null) {
            req.contentType(JSON).content(body);
        }
        return mvc.perform(req);
    }

    private long version(SignedUp who, String id) throws Exception {
        return ((Number) JsonPath.read(read(who, URL + "/" + id).andReturn().getResponse().getContentAsString(), "$.version")).longValue();
    }

    private void entryRefused(SignedUp who, String id, String line, String amount, String on, String code, int http) throws Exception {
        send(who, post(URL + "/" + id + "/entries").header("If-Match", "\"" + version(who, id) + "\""), entry(line, amount, on, null, null))
                .andExpect(status().is(http)).andExpect(jsonPath("$.code").value(code));
    }

    private static String entry(String line, String amount, String on, String reference, String note) {
        return "{\"lineId\":\"%s\",\"amount\":\"%s\",\"collectedOn\":\"%s\"%s%s}".formatted(line, amount, on,
                reference == null ? "" : ",\"reference\":\"" + reference + "\"", note == null ? "" : ",\"note\":\"" + note + "\"");
    }

    private static String create(World w, UUID... invoices) {
        StringBuilder sb = new StringBuilder();
        for (UUID i : invoices) {
            sb.append(sb.length() == 0 ? "" : ",").append("{\"customerId\":\"%s\",\"invoiceId\":\"%s\"}".formatted(w.customer(), i));
        }
        return "{\"salesmanId\":\"%s\",\"invoices\":[%s]}".formatted(w.salesman(), sb);
    }

    private Integer count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private UUID salesman(SignedUp who, String code, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into salesman (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), code, name, active));
        return id;
    }

    private UUID invoice(SignedUp who, SupplierPaymentSupport.Books books, UUID customer, String docNo, String total) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    party_id, customer_name, payment_mode_label, status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'RETAIL', ?, 'Ravi Stores', 'CREDIT', 'POSTED', ?::numeric, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo,
                Date.valueOf(SupplierPaymentSupport.TODAY.minusDays(5)), customer, total, now, now, now));
        return id;
    }
}
