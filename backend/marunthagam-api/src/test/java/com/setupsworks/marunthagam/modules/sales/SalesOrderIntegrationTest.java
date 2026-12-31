package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.modules.sales.api.DashboardCount;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleOrderCounts;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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

/**
 * Sales orders (/sales/orders, WHS-01) on PostgreSQL 17: create with a number from the SO series, price and discount
 * maths, the customer's discount cap, list / filter / detail, confirm with the credit check, cancel, versions,
 * idempotency, the database CHECKs, audit, the dashboard's order counts and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesOrderIntegrationTest {

    private static final String BASE = "/api/v1/sales-orders";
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
    Clock clock;

    @Autowired
    WholesaleOrderCounts counts;

    @MockitoBean
    EmailSender emailSender;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void createPriceListFilterAndDetailWithConsecutiveNumbersAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-main", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID beta = party(owner, "RETAILER", "Beta Medicals", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);

        String first = call(post(BASE).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body(alpha, null, null, "Phone order, deliver in the morning",
                        line(amox, "10", "2", "12.5", "10"), line(cetri, "2.5", "0", "3.3333", "0.01"))), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.matchesPattern("SO/\\d\\d-\\d\\d/00001")))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.source").value("PHONE"))
                .andExpect(jsonPath("$.docDate").value(LocalDate.now(clock).toString()))
                .andExpect(jsonPath("$.customer.name").value("Alpha Retail"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                // 10 x 12.5 less 10% = 112.5 (the 2 free cost nothing); 2.5 x 3.3333 less 0.01% = 8.3324.
                .andExpect(jsonPath("$.lines[0].amount").value("112.5000"))
                .andExpect(jsonPath("$.lines[0].freeQty").value("2.000"))
                .andExpect(jsonPath("$.lines[0].discountPct").value("10.00"))
                .andExpect(jsonPath("$.lines[1].amount").value("8.3324"))
                .andExpect(jsonPath("$.subtotal").value("120.8324"))
                .andExpect(jsonPath("$.creditExposure").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");
        String secondId = createOrder(owner, beta, line(amox, "1", "0"));
        call(get(BASE + "/" + secondId), owner).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00002")));

        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].id").value(secondId))
                .andExpect(jsonPath("$.items[0].customerName").value("Beta Medicals"))
                .andExpect(jsonPath("$.items[1].lineCount").value(2))
                .andExpect(jsonPath("$.items[1].subtotal").value("120.8324"));
        call(get(BASE + "?customerId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=beta"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?status=DRAFT"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=confirmed"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=b"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_SEARCH_TOO_SHORT"));
        call(get(BASE + "?status=SHIPPED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_STATUS_INVALID"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_DATE_RANGE_INVALID"));
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches[0].code").value("MAIN"))
                .andExpect(jsonPath("$.statuses[*]").value(org.hamcrest.Matchers.contains("DRAFT", "CONFIRMED", "CANCELLED")))
                .andExpect(jsonPath("$.sources[*].code").value(org.hamcrest.Matchers.hasItems("PHONE", "WHATSAPP")));

        assertThat(auditCount(owner)).isEqualTo(2);
        assertThat(firstId).isNotBlank();
    }

    @Test
    void aDraftIsRewrittenUnderIfMatchAndNothingElseCanBe() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-edit", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID beta = party(owner, "RETAILER", "Beta Medicals", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        partyTerms(owner, beta, null, "10");
        String id = createOrder(owner, alpha, line(amox, "10", "12.5"));
        String url = BASE + "/" + id;
        String docNo = JsonPath.read(call(get(url), owner).andReturn().getResponse().getContentAsString(), "$.docNo");
        String changed = body(beta, null, null, "Changed on the phone", line(cetri, "3", "1", "20", "10"), line(amox, "1", "5"));

        call(put(url).contentType(JSON).content(changed), owner).andExpect(status().isPreconditionRequired());
        call(put(url).contentType(JSON).header("If-Match", "\"7\"").content(changed), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        // Amounts are worked out again on the server: 3 x 20 less 10% = 54, plus 5.
        call(put(url).contentType(JSON).header("If-Match", "\"0\"").content(changed), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.docNo").value(docNo))
                .andExpect(jsonPath("$.customer.name").value("Beta Medicals")).andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].itemName").value("Cetirizine 10")).andExpect(jsonPath("$.lines[0].freeQty").value("1.000"))
                .andExpect(jsonPath("$.subtotal").value("59.0000")).andExpect(jsonPath("$.notes").value("Changed on the phone"));
        // The rules of a new order hold: the discount cap, one line per medicine, an expected date, a typed source.
        call(put(url).contentType(JSON).header("If-Match", "\"1\"").content(body(beta, null, null, null, line(amox, "1", "0", "5", "11"))), owner)
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("SALES_ORDER_DISCOUNT_ABOVE_CAP"));
        call(put(url).contentType(JSON).header("If-Match", "\"1\"").content(body(beta, null, null, null, line(amox, "1", "5"), line(amox, "2", "5"))), owner)
                .andExpect(status().is(422));
        call(put(url).contentType(JSON).header("If-Match", "\"1\"").content(body(beta, null, LocalDate.now(clock).minusDays(1).toString(), null, line(amox, "1", "5"))), owner)
                .andExpect(status().isBadRequest());
        call(put(url).contentType(JSON).header("If-Match", "\"1\"").content(changed.replace("\"PHONE\"", "\"PORTAL\"")), owner)
                .andExpect(status().isBadRequest());

        // Another business can't reach it; a biller may not change it; an order a retailer sent is not ours to rewrite.
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "so-edit-b", "items-terms");
        books(stranger);
        call(put(url).contentType(JSON).header("If-Match", "\"1\"").content(changed), stranger).andExpect(status().isNotFound());
        String biller = staff(owner, "BILLING_OPERATOR", books.branch());
        mvc.perform(put(url).header("Authorization", biller).contentType(JSON).header("If-Match", "\"1\"").content(changed))
                .andExpect(status().isForbidden());
        String sent = createOrder(owner, beta, line(amox, "1", "5"));
        com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update sales_order set source = 'PORTAL' where id = ?::uuid", sent));
        call(put(BASE + "/" + sent).contentType(JSON).header("If-Match", "\"0\"").content(changed), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_ORDER_FROM_RETAILER"));

        confirm(owner, id, 1).andExpect(status().isOk());
        call(put(url).contentType(JSON).header("If-Match", "\"2\"").content(changed), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_DRAFT"));
    }

    @Test
    void everyFieldRuleIsEnforcedAndTheDiscountCapHolds() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-rules", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID gone = party(owner, "CUSTOMER", "Dormant Medicals", false);
        UUID supplier = party(owner, "SUPPLIER", "A Supplier", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID off = item(owner, "Retired Tablet", false);
        partyTerms(owner, alpha, null, "10");

        post400(owner, body(alpha, null, null, null)); // no lines
        post400(owner, body(alpha, null, null, null, line(amox, "0", "1")));
        post400(owner, body(alpha, null, null, null, line(amox, "1", "1.00001")));
        post400(owner, body(alpha, null, null, null, line(amox, "1", "0", "1", "100.5")));
        post400(owner, body(alpha, null, null, null, line(amox, "1", "-1", "1", "0")));
        post400(owner, body(alpha, null, LocalDate.now(clock).minusDays(1).toString(), null, line(amox, "1", "1")));
        post400(owner, body(alpha, null, null, "x".repeat(501), line(amox, "1", "1")));
        // An unknown order source is refused with its code.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "1"))
                .replace("PHONE", "CARRIER_PIGEON")), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_SOURCE_INVALID"));
        // Same medicine twice, an inactive medicine / customer, a supplier as the customer.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "1"), line(amox, "2", "1"))),
                owner).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_ORDER_DUPLICATE_ITEM"));
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(off, "1", "1"))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_ORDER_ITEM_INACTIVE"));
        call(post(BASE).contentType(JSON).content(body(gone, null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_ORDER_CUSTOMER_INACTIVE"));
        call(post(BASE).contentType(JSON).content(body(supplier, null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
        call(post(BASE).contentType(JSON).content(body(UUID.randomUUID(), null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(status().isNotFound());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(UUID.randomUUID(), "1", "1"))), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_ORDER_ITEM_NOT_FOUND"));

        // The customer's cap is 10%: 10 passes, 10.01 does not, and the screen's terms call shows both numbers.
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "0", "100", "10"))), owner)
                .andExpect(status().isCreated());
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "0", "100", "10.01"))), owner)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_DISCOUNT_ABOVE_CAP"));
        call(get(BASE + "/customer-terms/" + alpha), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alpha Retail")).andExpect(jsonPath("$.maxDiscountPct").value("10.00"))
                .andExpect(jsonPath("$.creditLimit").doesNotExist()).andExpect(jsonPath("$.outstanding").value("0.0000"));
        call(get(BASE + "/customer-terms/" + supplier), owner).andExpect(status().isNotFound());

        // Only the created order exists; refused requests left nothing behind and no number was used up.
        assertThat(jdbcCount(owner, "select count(*) from sales_order")).isEqualTo(1);
        call(post(BASE).contentType(JSON).content(body(alpha, null, null, null, line(amox, "1", "1"))), owner)
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("/00002")));

        // The database repeats the rules (a wrong amount, a free quantity below 0, a status outside the machine).
        UUID id = UUID.fromString(createOrder(owner, alpha, line(amox, "3", "1"), line(item(owner, "Second", true), "1", "1")));
        assertRejected(owner, "update sales_order_line set amount = amount + 0.0001 where order_id = ?", id);
        assertRejected(owner, "update sales_order_line set free_qty = -1 where order_id = ?", id);
        assertRejected(owner, "update sales_order_line set discount_pct = 100.01 where order_id = ?", id);
        assertRejected(owner, "update sales_order set status = 'SHIPPED' where id = ?", id);
        assertRejected(owner, "update sales_order set status = 'CONFIRMED' where id = ?", id); // no confirmed_at
    }

    @Test
    void confirmRunsTheCreditCheckAndAnOverrideLetsOneOrderThrough() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-credit", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        partyTerms(owner, alpha, "1000", null);

        String small = createOrder(owner, alpha, line(amox, "8", "100")); // 800
        String more = createOrder(owner, alpha, line(amox, "3", "100"));  // 300
        confirm(owner, small, 0).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("CONFIRMED")).andExpect(jsonPath("$.confirmedAt").exists())
                .andExpect(jsonPath("$.creditExposure").value("800.0000"))
                .andExpect(jsonPath("$.creditOverrideUsed").value(false));
        // 800 promised + 300 is over the 1000 limit: refused, the order stays a draft and nothing was kept.
        confirm(owner, more, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_CREDIT_LIMIT_EXCEEDED"));
        call(get(BASE + "/" + more), owner).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(0));
        call(get(BASE + "/customer-terms/" + alpha), owner).andExpect(jsonPath("$.creditLimit").value("1000.0000"))
                .andExpect(jsonPath("$.openOrders").value("800.0000")).andExpect(jsonPath("$.available").value("200.0000"));

        // Cancelling the 800 order gives the credit back, so the 300 one now fits.
        cancel(owner, small, 1, "Customer changed their mind").andExpect(status().isOk());
        confirm(owner, more, 0).andExpect(status().isOk()).andExpect(jsonPath("$.creditExposure").value("300.0000"));

        // A customer with no limit is never checked.
        UUID free = party(owner, "CUSTOMER", "No Limit Stores", true);
        String huge = createOrder(owner, free, line(amox, "99999", "999999"));
        confirm(owner, huge, 0).andExpect(status().isOk());
    }

    @Test
    void confirmAndCancelFollowTheStatusMachineUnderIfMatch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-status", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = createOrder(owner, alpha, line(amox, "1", "10"));

        mvc.perform(post(BASE + "/" + id + "/confirm").header("Authorization", owner.bearer()))
                .andExpect(status().isPreconditionRequired());
        confirm(owner, id, 7).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        confirm(owner, id, 0).andExpect(status().isOk());
        confirm(owner, id, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_DRAFT"));
        cancel(owner, id, 1, "   ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_REASON_INVALID"));
        cancel(owner, id, 1, "Out of stock").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Out of stock")).andExpect(header().string("ETag", "\"2\""));
        cancel(owner, id, 2, "Again").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_CANCELLABLE"));
        confirm(owner, id, 2).andExpect(status().isConflict());
        // A draft can be cancelled too.
        String draft = createOrder(owner, alpha, line(amox, "1", "10"));
        cancel(owner, draft, 0, "Duplicate").andExpect(status().isOk());

        // create + confirm + cancel + create + cancel: one audit entry each.
        assertThat(auditCount(owner)).isEqualTo(5);
        assertThat(jdbcCount(owner, "select count(*) from sales_order where status = 'CANCELLED'")).isEqualTo(2);
    }

    @Test
    void idempotencyKeyReturnsTheFirstOrderAndAnotherCustomerIsAMismatch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-idem", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID beta = party(owner, "CUSTOMER", "Beta Medicals", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String key = UUID.randomUUID().toString();
        String json = body(alpha, null, null, null, line(amox, "5", "10"));

        String created = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(json), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value((String) JsonPath.read(created, "$.id")));
        assertThat(jdbcCount(owner, "select count(*) from sales_order")).isEqualTo(1);
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body(beta, null, null, null, line(amox, "5", "10"))),
                owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
    }

    @Test
    void theDashboardSeesEveryStatusInLifecycleOrderWithZeros() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-dash", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID alpha = party(owner, "CUSTOMER", "Alpha Retail", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        assertThat(tenantCounts(owner)).extracting("code", "count")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("DRAFT", 0L),
                        org.assertj.core.groups.Tuple.tuple("CONFIRMED", 0L),
                        org.assertj.core.groups.Tuple.tuple("CANCELLED", 0L));
        String a = createOrder(owner, alpha, line(amox, "1", "10"));
        createOrder(owner, alpha, line(amox, "2", "10"));
        confirm(owner, a, 0).andExpect(status().isOk());
        assertThat(tenantCounts(owner)).extracting("label", "count")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Draft", 1L),
                        org.assertj.core.groups.Tuple.tuple("Confirmed", 1L),
                        org.assertj.core.groups.Tuple.tuple("Cancelled", 0L));
    }

    @Test
    void permissionsBranchAndAnotherBusinessSeesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "so-tenant-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "so-tenant-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        series(a, booksA.branch(), booksA.fy(), "SO");
        series(b, booksB.branch(), booksB.fy(), "SO");
        UUID customerA = party(a, "CUSTOMER", "A's Customer", true);
        UUID itemA = item(a, "A's Item", true);
        UUID customerB = party(b, "CUSTOMER", "B's Customer", true);
        UUID itemB = item(b, "B's Item", true);
        String id = createOrder(a, customerA, line(itemA, "1", "10"));

        // B sees none of A's orders and can't read, confirm or cancel one, nor order for A's customer or medicine.
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/" + id), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
        confirm(b, id, 0).andExpect(status().isNotFound());
        cancel(b, id, 0, "Not mine").andExpect(status().isNotFound());
        call(get(BASE + "/customer-terms/" + customerA), b).andExpect(status().isNotFound());
        call(post(BASE).contentType(JSON).content(body(customerA, null, null, null, line(itemB, "1", "1"))), b)
                .andExpect(status().isNotFound());
        call(post(BASE).contentType(JSON).content(body(customerB, null, null, null, line(itemA, "1", "1"))), b)
                .andExpect(status().isNotFound());
        call(post(BASE).contentType(JSON).content(body(customerB, booksA.branch().toString(), null, null, line(itemB, "1", "1"))), b)
                .andExpect(status().isBadRequest());
        assertThat(jdbcCount(a, "select count(*) from sales_order where status = 'DRAFT'")).isEqualTo(1);
        assertThat(tenantCounts(b)).extracting("count").containsExactly(0L, 0L, 0L);

        // A signed-out call, and a role without the permission, are refused.
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        String cashier = staff(a, "BILLING_OPERATOR", booksA.branch());
        mvc.perform(get(BASE).header("Authorization", cashier)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(BASE + "/" + id + "/confirm").header("Authorization", cashier).header("If-Match", "\"0\""))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    /** The dashboard calls the counts inside the signed-in request; a test thread has to bring the tenant itself (RLS). */
    /** WHS-01 inbox: orders from outside (phone, WhatsApp) are told apart from the rest; the sources endpoint, filters, tenants and roles. */
    @Test
    void theRetailerInboxShowsOnlyOrdersThatCameInFromOutside() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "so-inbox", "items-terms");
        Books books = books(owner);
        series(owner, books.branch(), books.fy(), "SO");
        UUID shop = party(owner, "RETAILER", "Gamma Medicals", true);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String phone = createOrder(owner, shop, line(amox, "1", "10"));
        String whatsapp = createOrder(owner, shop, line(amox, "2", "10"));
        String visit = createOrder(owner, shop, line(amox, "3", "10"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update sales_order set source = 'WHATSAPP' where id = ?::uuid", whatsapp));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update sales_order set source = 'VISIT' where id = ?::uuid", visit));

        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?incoming=true"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?incoming=true&status=DRAFT"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?incoming=true&status=CONFIRMED"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?source=VISIT"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(visit));
        call(get(BASE + "?source=WHATSAPP&incoming=true"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?source=NOPE"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_ORDER_SOURCE_INVALID"));
        call(get(BASE + "/sources"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(6)).andExpect(jsonPath("$[?(@.code=='MENO')].incoming").value(true)).andExpect(jsonPath("$[?(@.code=='PORTAL')].incoming").value(true)).andExpect(jsonPath("$[?(@.code=='PHONE')].incoming").value(true))
                .andExpect(jsonPath("$[?(@.code=='VISIT')].incoming").value(false));
        assertThat(phone).isNotBlank();

        SignedUp other = CrossTenantSupport.signUp(mvc, "so-inbox2", "items-terms");
        call(get(BASE + "?incoming=true"), other).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(BASE + "/sources").header("Authorization", staff(owner, "BILLING_OPERATOR", books.branch()))).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/sources")).andExpect(status().isUnauthorized());
    }

    private List<DashboardCount> tenantCounts(SignedUp who) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> counts.byStatus(who.tenantId()));
    }

    private void post400(SignedUp who, String json) throws Exception {
        call(post(BASE).contentType(JSON).content(json), who).andExpect(status().isBadRequest());
    }

    private ResultActions confirm(SignedUp who, String id, long version) throws Exception {
        return call(post(BASE + "/" + id + "/confirm").header("If-Match", "\"" + version + "\""), who);
    }

    private ResultActions cancel(SignedUp who, String id, long version, String reason) throws Exception {
        return call(post(BASE + "/" + id + "/cancel").contentType(JSON).header("If-Match", "\"" + version + "\"")
                .content("{\"reason\":\"%s\"}".formatted(reason)), who);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String line(UUID item, String qty, String rate) {
        return line(item, qty, "0", rate, "0");
    }

    private static String line(UUID item, String qty, String free, String rate, String discount) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"freeQty\":\"%s\",\"rate\":\"%s\",\"discountPct\":\"%s\"}"
                .formatted(item, qty, free, rate, discount);
    }

    private static String body(UUID customer, String branch, String expected, String notes, String... lines) {
        StringBuilder sb = new StringBuilder("{\"customerId\":\"").append(customer).append("\",\"source\":\"PHONE\"");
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

    private String createOrder(SignedUp who, UUID customer, String... lines) throws Exception {
        String res = call(post(BASE).contentType(JSON).content(body(customer, null, null, null, lines)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private int auditCount(SignedUp who) {
        return jdbcCount(who, "select count(*) from audit_log where entity_type = 'SALES_ORDER'");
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
                "{\"branchId\":\"%s\",\"docType\":\"SO\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}"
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

    private void partyTerms(SignedUp who, UUID party, String creditLimit, String maxDiscount) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set credit_limit = ?::numeric, max_discount_pct = ?::numeric where id = ?", creditLimit,
                maxDiscount, party));
    }
}
