package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;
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

/** Replacement management (/api/v1/replacements, RET-07) on PostgreSQL 17: promise, supply from an invoice, fulfil, cancel, limits, permissions, another business. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ReplacementIntegrationTest {

    private static final String URL = "/api/v1/replacements";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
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

    private record World(SignedUp owner, UUID company, UUID branch, UUID fy, UUID customer, UUID item, UUID returnLine) {
    }

    private <T> T as(SignedUp who, java.util.function.Supplier<T> c) {
        return TenantContext.callAs(who.tenantId(), who.userId(), c);
    }

    /** A business with a customer who returned 10 of one medicine (return line qty 10). */
    private World world(String slug) throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, slug, "items-terms");
        UUID company = Uuids.v7(), branch = Uuids.v7(), fy = Uuids.v7(), customer = Uuids.v7(), item = Uuids.v7(), ret = Uuids.v7(), retLine = Uuids.v7();
        as(o, () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, o.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, o.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, ?, ?, ?, now(), now())", fy, o.tenantId(), company,
                    Date.valueOf(TODAY.minusDays(200)), Date.valueOf(TODAY.plusDays(160)), Date.valueOf(TODAY.minusDays(200)));
            jdbc.update("insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at) values (?, ?, ?, 'RPL', ?, 'RPL', 6, now(), now())", Uuids.v7(), o.tenantId(), branch, fy);
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Ravi Stores', true, now(), now())", customer, o.tenantId());
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Paracetamol 500', true, now(), now())", item, o.tenantId());
            jdbc.update("insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, party_id, customer_name, reason_code, created_at, updated_at) values (?, ?, ?, ?, 'SR/0001', current_date, ?, 'Ravi Stores', 'DAMAGED', now(), now())", ret, o.tenantId(), branch, fy, customer);
            jdbc.update("insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, line_total, created_at, updated_at) values (?, ?, ?, ?, 1, ?, 'Paracetamol 500', 10, 10, 12, 100, 112, now(), now())", retLine, o.tenantId(), branch, ret, item);
            return null;
        });
        return new World(o, company, branch, fy, customer, item, retLine);
    }

    /** A posted invoice of the customer with one line of the medicine, marked as replacement or not. */
    private UUID invoice(World w, String docNo, String qty, boolean replacement) {
        UUID id = Uuids.v7();
        as(w.owner(), () -> {
            jdbc.update("insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type, party_id, customer_name, status, grand_total, posted_at, created_at, updated_at) values (?, ?, ?, ?, ?, ?, current_date, 'WHOLESALE', ?, 'Ravi Stores', 'POSTED', 0, now(), now(), now())",
                    id, w.owner().tenantId(), w.branch(), w.company(), w.fy(), docNo, w.customer());
            jdbc.update("insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, line_total, replacement, created_at, updated_at) values (?, ?, ?, ?, 1, ?, 'Paracetamol 500', ?::numeric, 10, 12, 0, 0, ?, now(), now())",
                    Uuids.v7(), w.owner().tenantId(), w.branch(), id, w.item(), qty, replacement);
            return null;
        });
        return id;
    }

    private ResultActions read(SignedUp who, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", who.bearer()));
    }

    private ResultActions send(String bearer, MockHttpServletRequestBuilder req, String body, String ifMatch) throws Exception {
        req.header("Authorization", bearer).contentType(JSON).content(body);
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private static String create(World w, String qty) {
        return "{\"customerId\":\"%s\",\"notes\":\"Damaged in transit\",\"lines\":[{\"returnLineId\":\"%s\",\"qty\":\"%s\"}]}".formatted(w.customer(), w.returnLine(), qty);
    }

    @Test
    void aReturnIsReplacedInKindInTwoSuppliesAndFulfilled() throws Exception {
        World w = world("rpl-main");
        SignedUp o = w.owner();
        read(o, URL + "/return-lines?customerId=" + w.customer()).andExpect(jsonPath("$[0].available").value("10")).andExpect(jsonPath("$[0].returnNo").value("SR/0001"));

        send(o.bearer(), post(URL), create(w, "11"), null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_QTY_EXCEEDS_RETURNED"));
        send(o.bearer(), post(URL), create(w, "0"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_QTY_INVALID"));
        String key = UUID.randomUUID().toString();
        String made = send(o.bearer(), post(URL).header("Idempotency-Key", key), create(w, "6"), null).andExpect(status().isCreated()).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("000001")))
                .andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.qtyDue").value("6")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        String lineId = JsonPath.read(made, "$.lines[0].id");
        send(o.bearer(), post(URL).header("Idempotency-Key", key), create(w, "6"), null).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        // Only 4 are left to promise on that return line.
        read(o, URL + "/return-lines?customerId=" + w.customer()).andExpect(jsonPath("$[0].available").value("4")).andExpect(jsonPath("$[0].promised").value("6"));
        send(o.bearer(), post(URL), create(w, "5"), null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_QTY_EXCEEDS_RETURNED"));
        read(o, URL + "?status=OPEN").andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.summary.pendingQty").value("6")).andExpect(jsonPath("$.items[0].ageDays").value(0));

        // An ordinary invoice line is no replacement; a marked one of 4 is.
        UUID plain = invoice(w, "INV-PLAIN", "6", false);
        UUID rep = invoice(w, "INV-REP", "4", true);
        read(o, URL + "/" + id + "/invoices").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].invoiceNo").value("INV-REP")).andExpect(jsonPath("$[0].items[0].free").value("4"));
        String body = "{\"invoiceId\":\"%s\",\"lines\":[{\"lineId\":\"%s\",\"qty\":\"%s\"}]}";
        send(o.bearer(), post(URL + "/" + id + "/supplies"), body.formatted(plain, lineId, "1"), "\"0\"").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_INVOICE_INVALID"));
        send(o.bearer(), post(URL + "/" + id + "/supplies"), body.formatted(rep, lineId, "5"), "\"0\"").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_QTY_EXCEEDS_INVOICE"));
        send(o.bearer(), post(URL + "/" + id + "/supplies"), body.formatted(rep, lineId, "4"), "\"9\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        send(o.bearer(), post(URL + "/" + id + "/supplies"), body.formatted(rep, lineId, "4"), "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.qtyReplaced").value("4"))
                .andExpect(jsonPath("$.lines[0].remaining").value("2")).andExpect(jsonPath("$.supplies.length()").value(1));
        // The invoice's replacement quantity is used up; a cancelled-out promise can't be cancelled now.
        read(o, URL + "/" + id + "/invoices").andExpect(jsonPath("$.length()").value(0));
        send(o.bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"No longer needed\"}", "\"1\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_NOT_CANCELLABLE"));
        UUID rep2 = invoice(w, "INV-REP2", "5", true);
        send(o.bearer(), post(URL + "/" + id + "/supplies"), body.formatted(rep2, lineId, "2"), "\"1\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FULFILLED")).andExpect(jsonPath("$.qtyReplaced").value("6"));
        send(o.bearer(), post(URL + "/" + id + "/supplies"), body.formatted(rep2, lineId, "1"), "\"2\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_NOT_OPEN"));
        read(o, URL + "?status=FULFILLED").andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.summary.fulfilled").value(1)).andExpect(jsonPath("$.summary.pendingQty").value("0"));
        read(o, URL + "?q=a").andExpect(status().isBadRequest());
        read(o, URL + "?status=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void anUnsuppliedPromiseCanBeCancelledAndFreesTheReturn() throws Exception {
        World w = world("rpl-cancel");
        SignedUp o = w.owner();
        String id = JsonPath.read(send(o.bearer(), post(URL), create(w, "10"), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        read(o, URL + "/return-lines?customerId=" + w.customer()).andExpect(jsonPath("$.length()").value(0));
        send(o.bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"\"}", "\"0\"").andExpect(status().isBadRequest());
        send(o.bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"Credit note instead\"}", "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        read(o, URL + "/return-lines?customerId=" + w.customer()).andExpect(jsonPath("$[0].available").value("10"));
        send(o.bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"Again\"}", "\"1\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_REPLACEMENT_NOT_OPEN"));
    }

    @Test
    void aReturnLineOnAReplacementStaysWithWhatWasReplaced() throws Exception {
        World w = world("rpl-edit");
        SignedUp o = w.owner();
        UUID bill = invoice(w, "INV-SOLD", "10", false);
        String sold = as(o, () -> {
            String line = jdbc.queryForObject("select id::text from sales_line where invoice_id = ?", String.class, bill);
            jdbc.update("update sales_return_line set sales_line_id = ?::uuid where id = ?", line, w.returnLine());
            jdbc.update("update sales_return set sales_invoice_id = ? where return_no = 'SR/0001'", bill);
            jdbc.update("insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, line_total, created_at, updated_at) "
                    + "select ?, tenant_id, branch_id, invoice_id, 2, item_id, item_name, 5, rate, gst_rate, taxable, line_total, now(), now() from sales_line where id = ?::uuid", Uuids.v7(), line);
            return line;
        });
        send(o.bearer(), post(URL), create(w, "6"), null).andExpect(status().isCreated());
        String url = "/api/v1/sales-returns/" + as(o, () -> jdbc.queryForObject("select id::text from sales_return", String.class));
        String second = as(o, () -> jdbc.queryForObject("select id::text from sales_line where line_no = 2", String.class));
        String body = "{\"reasonCode\":\"DAMAGED\",\"lines\":[{\"salesLineId\":\"%s\",\"qty\":\"%s\"}]}";
        send(o.bearer(), put(url), body.formatted(sold, "5"), "\"0\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_SALES_LINE_REPLACED"));
        send(o.bearer(), put(url), body.formatted(second, "1"), "\"0\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_SALES_LINE_REPLACED"));
        send(o.bearer(), put(url), body.formatted(sold, "7"), "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].qty").value("7.0000"));
        read(o, URL + "/return-lines?customerId=" + w.customer()).andExpect(jsonPath("$[0].available").value("1"));
    }

    @Test
    void theDatabaseRefusesMoreReplacedThanDue() throws Exception {
        World w = world("rpl-db");
        String id = JsonPath.read(send(w.owner().bearer(), post(URL), create(w, "5"), null).andReturn().getResponse().getContentAsString(), "$.id");
        assertThatThrownBy(() -> as(w.owner(), () -> jdbc.update("update replacement_line set qty_replaced = 6 where replacement_id = ?::uuid", id))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> as(w.owner(), () -> jdbc.update("update replacement set status = 'CANCELLED' where id = ?::uuid", id))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void permissionsAndAnotherBusinessAreRefused() throws Exception {
        World a = world("rpl-a");
        World b = world("rpl-b");
        String id = JsonPath.read(send(a.owner().bearer(), post(URL), create(a, "3"), null).andReturn().getResponse().getContentAsString(), "$.id");
        String clerk = staff(a.owner(), "PHARMACIST");
        mvc.perform(get(URL).header("Authorization", clerk)).andExpect(status().isForbidden());
        send(clerk, post(URL), create(a, "1"), null).andExpect(status().isForbidden());

        read(b.owner(), URL).andExpect(jsonPath("$.items.length()").value(0));
        read(b.owner(), URL + "/" + id).andExpect(status().isNotFound());
        read(b.owner(), URL + "/" + id + "/invoices").andExpect(status().isNotFound());
        read(b.owner(), URL + "/return-lines?customerId=" + a.customer()).andExpect(status().isNotFound());
        send(b.owner().bearer(), post(URL), create(a, "1"), null).andExpect(status().isNotFound());
        send(b.owner().bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"x\"}", "\"0\"").andExpect(status().isNotFound());
        send(b.owner().bearer(), post(URL + "/" + id + "/supplies"), "{\"invoiceId\":\"%s\",\"lines\":[{\"lineId\":\"%s\",\"qty\":\"1\"}]}".formatted(UUID.randomUUID(), UUID.randomUUID()), "\"0\"").andExpect(status().isNotFound());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), java.time.Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
