package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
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
 * Suspended (held) bills (POS-09, /api/v1/sales/held-bills) on PostgreSQL 17: hold with an Idempotency-Key, the
 * snapshot of lines, every validation layer, list filters / paging / summary, the limits, discard under If-Match,
 * audit, the database CHECKs, permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.sales.held-max-lines=3",
        "meno.sales.held-max-open=6"
})
@AutoConfigureMockMvc
class HeldBillIntegrationTest {

    private static final String BASE = "/api/v1/sales/held-bills";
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

    private record Books(UUID company, UUID branch) {
    }

    @Test
    void holdReadAndReplayWithTheLinesKeptAsSent() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-main", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        UUID batch = batch(owner, books.branch(), amox, "B-101");
        UUID customer = party(owner, "CUSTOMER", "Asha Devi", true);
        String key = UUID.randomUUID().toString();
        String body = "{\"label\":\"  Counter 2 /  lady in red \",\"partyId\":\"%s\",\"customerName\":\"ignored\",\"notes\":\"Fetching her card\","
                .formatted(customer) + "\"lines\":[" + line(amox, batch, "10", "1", "12.5", "11.25", "10")
                + "," + line(cetri, null, "2.5", null, null, null, null) + "]}";

        String created = call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location")).andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.status").value("HELD")).andExpect(jsonPath("$.label").value("Counter 2 / lady in red"))
                .andExpect(jsonPath("$.customerName").value("Asha Devi")) // the master's name, not the typed one
                .andExpect(jsonPath("$.partyId").value(customer.toString()))
                .andExpect(jsonPath("$.branchName").value("Main shop")).andExpect(jsonPath("$.heldById").value(owner.userId().toString()))
                .andExpect(jsonPath("$.heldByName").value("Owner held-main")).andExpect(jsonPath("$.lineCount").value(2))
                .andExpect(jsonPath("$.qtyTotal").value("12.5"))
                .andExpect(jsonPath("$.lines[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.lines[0].batchNo").value("B-101"))
                .andExpect(jsonPath("$.lines[0].qty").value("10")).andExpect(jsonPath("$.lines[0].freeQty").value("1"))
                .andExpect(jsonPath("$.lines[0].mrp").value("12.5")).andExpect(jsonPath("$.lines[0].rate").value("11.25"))
                .andExpect(jsonPath("$.lines[0].discountPct").value("10"))
                .andExpect(jsonPath("$.lines[1].batchId").doesNotExist()).andExpect(jsonPath("$.lines[1].mrp").doesNotExist())
                .andExpect(jsonPath("$.lines[1].freeQty").value("0")).andExpect(jsonPath("$.lines[1].qty").value("2.5"))
                .andExpect(jsonPath("$.actions[0].key").value("RESUME")).andExpect(jsonPath("$.actions[0].available").value(true))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        // Same key again: the first bill, 200 and the replay header, nothing new written or audited.
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(body), owner)
                .andExpect(status().isOk()).andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(id));
        assertThat(jdbcCount(owner, "select count(*) from held_bill")).isEqualTo(1);
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'HELD_BILL' and action = 'CREATE'")).isEqualTo(1);
        // A used key with another branch is a mismatch.
        UUID second = branch(owner, books.company(), "Second shop", "SEC");
        call(post(BASE).contentType(JSON).header("Idempotency-Key", key).content(
                "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(second, line(amox, null, "1", null, null, null, null))), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));

        call(get(BASE + "/" + id), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.lines[0].lineNo").value(1));
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_NOT_FOUND"));
        call(get(BASE + "/not-a-uuid"), owner).andExpect(status().isBadRequest());

        // A bill without a customer or label is a walk-in; the typed name is kept.
        call(post(BASE).contentType(JSON).content("{\"branchId\":\"%s\",\"customerName\":\"  Walk in  man \",\"lines\":[%s]}"
                .formatted(books.branch(), line(amox, null, "1", null, null, null, null))), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.customerName").value("Walk in man"))
                .andExpect(jsonPath("$.partyId").doesNotExist()).andExpect(jsonPath("$.label").doesNotExist());

        // The audit entry names the bill's lines but not the customer.
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'HELD_BILL' and entity_id = ?", String.class, id));
        assertThat(after).contains("Amoxicillin 250").contains("B-101").doesNotContain("Asha");
    }

    @Test
    void everyValidationLayerNamesTheField() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-valid", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        UUID inactive = item(owner, "Old Syrup", false);
        UUID batch = batch(owner, books.branch(), amox, "B-1");
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors", true);
        UUID gone = party(owner, "CUSTOMER", "Gone Customer", false);
        String ok = line(amox, null, "1", null, null, null, null);

        // API layer (Bean Validation): COMMON_VALIDATION_FAILED with errors[] and the nested path.
        hold(owner, "{\"lines\":[" + line(amox, null, "abc", null, null, null, null) + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED")).andExpect(jsonPath("$.errors[0].field").value("lines[0].qty"));
        hold(owner, "{\"lines\":[" + line(amox, null, "0", null, null, null, null) + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_HELD_QTY_INVALID")).andExpect(jsonPath("$.field").value("lines[0].qty"));
        hold(owner, "{\"lines\":[" + line(amox, null, "100000", null, null, null, null) + "]}").andExpect(status().isBadRequest());
        hold(owner, "{\"lines\":[" + line(amox, null, "1.00001", null, null, null, null) + "]}").andExpect(status().isBadRequest());
        hold(owner, "{\"lines\":[" + line(amox, null, "1", "-1", null, null, null) + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("lines[0].freeQty"));
        hold(owner, "{\"lines\":[" + line(amox, null, "1", null, "-5", null, null) + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("lines[0].mrp"));
        hold(owner, "{\"lines\":[" + line(amox, null, "1", null, null, "10000000", null) + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("lines[0].rate"));
        hold(owner, "{\"lines\":[" + line(amox, null, "1", null, null, null, "100.5") + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("lines[0].discountPct"));
        hold(owner, "{\"label\":\"" + "x".repeat(61) + "\",\"lines\":[" + ok + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("label"));
        hold(owner, "{\"label\":\"a\\tb\",\"lines\":[" + ok + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("label"));
        hold(owner, "{\"notes\":\"" + "n".repeat(201) + "\",\"lines\":[" + ok + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("notes"));
        hold(owner, "{\"customerName\":\"" + "c".repeat(201) + "\",\"lines\":[" + ok + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("customerName"));
        hold(owner, "{\"lines\":[]}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lines"));
        hold(owner, "{}").andExpect(status().isBadRequest());
        hold(owner, "{\"lines\":[{\"qty\":\"1\"}]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("lines[0].itemId"));
        // Limit values themselves are fine: label 60, notes 200, qty 99999.9999, discount 100.
        hold(owner, "{\"label\":\"" + "x".repeat(60) + "\",\"notes\":\"" + "n".repeat(200) + "\",\"lines\":["
                + line(amox, null, "99999.9999", "0", "0", "0", "100") + "]}").andExpect(status().isCreated());

        // Domain / service layer: lines (configuration max 3), medicine, batch, customer, branch.
        hold(owner, "{\"lines\":[" + ok + "," + ok + "," + ok + "," + ok + "]}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_HELD_TOO_MANY_LINES"));
        hold(owner, "{\"lines\":[" + ok + "," + ok + "," + ok + "]}").andExpect(status().isCreated()); // two batches of one medicine are fine
        hold(owner, "{\"lines\":[" + ok + "," + line(UUID.randomUUID(), null, "1", null, null, null, null) + "]}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_HELD_ITEM_NOT_FOUND"))
                .andExpect(jsonPath("$.field").value("lines[1].itemId"));
        hold(owner, "{\"lines\":[" + line(inactive, null, "1", null, null, null, null) + "]}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_HELD_ITEM_INACTIVE"));
        hold(owner, "{\"lines\":[" + line(amox, UUID.randomUUID(), "1", null, null, null, null) + "]}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_BATCH_NOT_FOUND"));
        hold(owner, "{\"lines\":[" + line(cetri, batch, "1", null, null, null, null) + "]}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_HELD_BATCH_MISMATCH"));
        UUID second = branch(owner, books.company(), "Second shop", "SEC");
        hold(owner, "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(second, line(amox, batch, "1", null, null, null, null)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_HELD_BATCH_MISMATCH")); // batch of the other branch
        hold(owner, "{\"branchId\":\"%s\",\"partyId\":\"%s\",\"lines\":[%s]}".formatted(books.branch(), supplier, ok)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_PARTY_NOT_FOUND")); // a supplier is not a customer
        hold(owner, "{\"branchId\":\"%s\",\"partyId\":\"%s\",\"lines\":[%s]}".formatted(books.branch(), gone, ok)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_HELD_PARTY_INACTIVE"));
        hold(owner, "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(UUID.randomUUID(), ok)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_BRANCH_NOT_FOUND"));
        // The owner works at every branch: with two, one must be chosen.
        hold(owner, "{\"lines\":[" + ok + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_HELD_BRANCH_REQUIRED"));
        hold(owner, "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(second, ok)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.branchName").value("Second shop"));

        // A manager at the main shop only: that is the default; the other branch is refused; none at all is refused.
        String manager = staff(owner, "BRANCH_MANAGER", books.branch());
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON).content("{\"lines\":[" + ok + "]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.branchName").value("Main shop"));
        mvc.perform(post(BASE).header("Authorization", manager).contentType(JSON)
                .content("{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(second, ok))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_HELD_BRANCH_INVALID"));
        String nowhere = staff(owner, "PHARMACIST");
        mvc.perform(post(BASE).header("Authorization", nowhere).contentType(JSON).content("{\"lines\":[" + ok + "]}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_HELD_NO_BRANCH"));
    }

    @Test
    void listFiltersPagingAndSummary() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-list", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books.company(), "Second shop", "SEC");
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID cetri = item(owner, "Cetirizine 10", true);
        String billingBearer = staff(owner, "BILLING_OPERATOR", books.branch());

        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.summary.openCount").value(0)).andExpect(jsonPath("$.summary.discardedCount").value(0))
                .andExpect(jsonPath("$.limits.maxLines").value(3)).andExpect(jsonPath("$.limits.maxOpenPerBranch").value(6))
                .andExpect(jsonPath("$.actions[0].key").value("RESUME")).andExpect(jsonPath("$.actions[0].available").value(true))
                .andExpect(jsonPath("$.actions[0].reason").doesNotExist());

        String first = holdAs(owner, "{\"branchId\":\"%s\",\"label\":\"Counter 1\",\"customerName\":\"Meena Kumari\",\"lines\":[%s]}"
                .formatted(books.branch(), line(amox, null, "2", null, null, null, null)));
        holdAs(owner, "{\"branchId\":\"%s\",\"label\":\"Counter 2\",\"lines\":[%s,%s]}".formatted(books.branch(),
                line(cetri, null, "1.5", null, null, null, null), line(amox, null, "3", null, null, null, null)));
        mvc.perform(post(BASE).header("Authorization", billingBearer).contentType(JSON)
                .content("{\"label\":\"Counter 3\",\"lines\":[" + line(cetri, null, "1", null, null, null, null) + "]}"))
                .andExpect(status().isCreated());
        holdAs(owner, "{\"branchId\":\"%s\",\"label\":\"Other shop\",\"lines\":[%s]}".formatted(second,
                line(amox, null, "1", null, null, null, null)));
        discard(owner, first, 0).andExpect(status().isOk());

        // Default = open bills only, newest first, of every branch; the summary counts both.
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.items[0].label").value("Other shop"))
                .andExpect(jsonPath("$.items[0].branchName").value("Second shop")).andExpect(jsonPath("$.items[1].label").value("Counter 3"))
                .andExpect(jsonPath("$.items[1].heldByName").value("Staff BILLING_OPERATOR"))
                .andExpect(jsonPath("$.items[2].label").value("Counter 2")).andExpect(jsonPath("$.items[2].lineCount").value(2))
                .andExpect(jsonPath("$.items[2].qtyTotal").value("4.5")).andExpect(jsonPath("$.summary.openCount").value(3))
                .andExpect(jsonPath("$.summary.discardedCount").value(1));
        call(get(BASE + "?status=DISCARDED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].label").value("Counter 1")).andExpect(jsonPath("$.items[0].status").value("DISCARDED"))
                .andExpect(jsonPath("$.items[0].customerName").value("Meena Kumari")).andExpect(jsonPath("$.summary.openCount").value(3));
        call(get(BASE + "?status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(BASE + "?status=all"), owner).andExpect(jsonPath("$.totalItems").value(4));
        call(get(BASE + "?status=RESUMED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_HELD_STATUS_INVALID"));
        call(get(BASE + "?status=bogus"), owner).andExpect(status().isBadRequest());

        // Branch, mine (the summary follows both), search by label, customer and medicine.
        call(get(BASE + "?branchId=" + second), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.summary.openCount").value(1)).andExpect(jsonPath("$.summary.discardedCount").value(0));
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?mine=true&status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.summary.openCount").value(2)).andExpect(jsonPath("$.summary.discardedCount").value(1));
        mvc.perform(get(BASE + "?mine=true").header("Authorization", billingBearer)).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].label").value("Counter 3"));
        call(get(BASE + "?mine=false"), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?q=counter"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=meena&status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=cetiri"), owner).andExpect(jsonPath("$.totalItems").value(2)); // by medicine name
        call(get(BASE).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0)); // a wildcard matches literally
        call(get(BASE + "?q=zzz"), owner).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "?q=c"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_HELD_SEARCH_TOO_SHORT"));
        call(get(BASE).param("q", " c "), owner).andExpect(status().isBadRequest());

        // Paging: size, page past the end is empty, bad numbers are 400, size is capped at 100.
        call(get(BASE + "?size=2&page=0"), owner).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].label").value("Counter 2"));
        call(get(BASE + "?size=2&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=100"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void theOpenLimitIsPerBranchAndFreedByDiscarding() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-limit", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books.company(), "Second shop", "SEC");
        UUID amox = item(owner, "Amoxicillin 250", true);
        String body = "{\"branchId\":\"%s\",\"lines\":[" + line(amox, null, "1", null, null, null, null) + "]}";
        String firstId = null;
        for (int i = 0; i < 6; i++) {
            String res = hold(owner, body.formatted(books.branch())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            firstId = firstId == null ? JsonPath.read(res, "$.id") : firstId;
        }
        hold(owner, body.formatted(books.branch())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_HELD_LIMIT_REACHED"));
        assertThat(jdbcCount(owner, "select count(*) from held_bill")).isEqualTo(6);
        // Another branch has its own allowance.
        hold(owner, body.formatted(second)).andExpect(status().isCreated());
        // A discarded bill no longer counts.
        discard(owner, firstId, 0).andExpect(status().isOk());
        hold(owner, body.formatted(books.branch())).andExpect(status().isCreated());
        hold(owner, body.formatted(books.branch())).andExpect(status().isConflict());
    }

    @Test
    void discardIsSoftUnderIfMatchAndAudited() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-discard", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = holdAs(owner, "{\"branchId\":\"%s\",\"label\":\"Counter 9\",\"lines\":[%s]}".formatted(books.branch(),
                line(amox, null, "1", null, null, null, null)));

        // Missing If-Match is 428, unreadable 400, stale 409, unknown id 404: nothing changes.
        call(post(BASE + "/" + id + "/discard"), owner).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(post(BASE + "/" + id + "/discard").header("If-Match", "abc"), owner).andExpect(status().isBadRequest());
        discard(owner, id, 7).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        discard(owner, UUID.randomUUID().toString(), 0).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_NOT_FOUND"));
        call(get(BASE + "/" + id), owner).andExpect(jsonPath("$.status").value("HELD")).andExpect(jsonPath("$.version").value(0));

        // Another person with sales.held.manage may discard it (counters change shifts).
        String pharmacist = staff(owner, "PHARMACIST", books.branch());
        mvc.perform(post(BASE + "/" + id + "/discard").header("Authorization", pharmacist).header("If-Match", "\"0\""))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.status").value("DISCARDED"))
                .andExpect(jsonPath("$.discardedAt").isNotEmpty()).andExpect(jsonPath("$.discardedByName").value("Staff PHARMACIST"))
                .andExpect(jsonPath("$.heldByName").value("Owner held-discard")).andExpect(jsonPath("$.version").value(1));

        // Discarding again is 409 "not held" (even with the old version), the bill and its lines are still there.
        discard(owner, id, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_HELD_NOT_HELD"));
        discard(owner, id, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_HELD_NOT_HELD"));
        call(get(BASE + "/" + id), owner).andExpect(jsonPath("$.status").value("DISCARDED")).andExpect(jsonPath("$.lines.length()").value(1));
        assertThat(jdbcCount(owner, "select count(*) from held_bill_line")).isEqualTo(1);

        // Audit: one create and one discard, the discard with before / after status.
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'HELD_BILL' and action = 'CREATE'")).isEqualTo(1);
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'HELD_BILL' and action = 'DISCARD'")).isEqualTo(1);
        String before = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select before::text from audit_log where entity_type = 'HELD_BILL' and action = 'DISCARD'", String.class));
        assertThat(before).contains("HELD");
    }

    @Test
    void theDatabaseHoldsTheShapeEvenIfTheAppIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-db", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250", true);
        String id = holdAs(owner, "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(books.branch(),
                line(amox, null, "1", null, null, null, null)));
        UUID billId = UUID.fromString(id);
        for (String sql : List.of(
                "update held_bill set status = 'BOGUS' where id = ?",
                "update held_bill set label = repeat('x', 61) where id = ?",
                "update held_bill set label = ' padded ' where id = ?",
                "update held_bill set label = E'tab\\there' where id = ?",
                "update held_bill set notes = repeat('n', 201) where id = ?",
                "update held_bill set customer_name = '' where id = ?",
                "update held_bill set status = 'DISCARDED' where id = ?", // discarded_at is required with it
                "update held_bill set discarded_at = now(), discarded_by = created_by where id = ?", // and only with it
                "update held_bill_line set qty = 0 where held_bill_id = ?",
                "update held_bill_line set qty = 100000 where held_bill_id = ?",
                "update held_bill_line set free_qty = -1 where held_bill_id = ?",
                "update held_bill_line set mrp = -1 where held_bill_id = ?",
                "update held_bill_line set rate = 10000000 where held_bill_id = ?",
                "update held_bill_line set discount_pct = 100.5 where held_bill_id = ?",
                "update held_bill_line set discount_pct = -0.1 where held_bill_id = ?",
                "update held_bill_line set batch_no = 'B1' where held_bill_id = ?", // a batch number needs its batch
                "update held_bill_line set line_no = 0 where held_bill_id = ?",
                "update held_bill_line set item_name = '' where held_bill_id = ?")) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(sql, billId)))
                    .as(sql).isInstanceOf(DataIntegrityViolationException.class);
        }
        // Another business's customer or branch can't be referenced, and the same line number can't repeat.
        SignedUp other = CrossTenantSupport.signUp(mvc, "held-db-other", "items-terms");
        UUID foreignParty = party(other, "CUSTOMER", "Foreign", true);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update held_bill set party_id = ? where id = ?", foreignParty, billId))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into held_bill_line (id, tenant_id, held_bill_id, line_no, item_id, item_name, qty, created_at, updated_at)
                values (?, ?, ?, 1, ?, 'Dup', 1, now(), now())""", Uuids.v7(), owner.tenantId(), billId, amox)))
                .isInstanceOf(DataIntegrityViolationException.class);
        // The row is unchanged by all of the refused statements.
        call(get(BASE + "/" + id), owner).andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.status").value("HELD"));
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "held-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "held-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        UUID amoxA = item(a, "Amoxicillin A", true);
        UUID batchA = batch(a, booksA.branch(), amoxA, "A-1");
        UUID partyA = party(a, "CUSTOMER", "Customer A", true);
        UUID amoxB = item(b, "Amoxicillin B", true);
        String idA = holdAs(a, "{\"branchId\":\"%s\",\"label\":\"A's bill\",\"lines\":[%s]}".formatted(booksA.branch(),
                line(amoxA, null, "1", null, null, null, null)));
        String idB = holdAs(b, "{\"branchId\":\"%s\",\"label\":\"B's bill\",\"lines\":[%s]}".formatted(booksB.branch(),
                line(amoxB, null, "1", null, null, null, null)));

        // B sees none of A's bills, can't read or discard them (404, never 403), and the lists are separate.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].label").value("B's bill"))
                .andExpect(jsonPath("$.summary.openCount").value(1));
        call(get(BASE + "?status=ALL&q=bill"), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/" + idA), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_HELD_NOT_FOUND"));
        discard(b, idA, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_HELD_NOT_FOUND"));
        call(get(BASE + "/" + idA), a).andExpect(jsonPath("$.status").value("HELD")).andExpect(jsonPath("$.version").value(0));
        // B can't hold a bill on A's branch, with A's medicine, batch or customer.
        hold(b, "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(booksA.branch(), line(amoxB, null, "1", null, null, null, null)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_HELD_BRANCH_NOT_FOUND"));
        hold(b, "{\"lines\":[%s]}".formatted(line(amoxA, null, "1", null, null, null, null))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_ITEM_NOT_FOUND"));
        hold(b, "{\"lines\":[%s]}".formatted(line(amoxB, batchA, "1", null, null, null, null))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_HELD_BATCH_NOT_FOUND"));
        hold(b, "{\"partyId\":\"%s\",\"lines\":[%s]}".formatted(partyA, line(amoxB, null, "1", null, null, null, null)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_HELD_PARTY_NOT_FOUND"));
        // The same Idempotency-Key in two businesses makes two bills (the key is per business and person).
        String key = UUID.randomUUID().toString();
        String okA = "{\"lines\":[" + line(amoxA, null, "1", null, null, null, null) + "]}";
        String okB = "{\"lines\":[" + line(amoxB, null, "1", null, null, null, null) + "]}";
        mvc.perform(post(BASE).header("Authorization", a.bearer()).header("Idempotency-Key", key).contentType(JSON).content(okA))
                .andExpect(status().isCreated());
        mvc.perform(post(BASE).header("Authorization", b.bearer()).header("Idempotency-Key", key).contentType(JSON).content(okB))
                .andExpect(status().isCreated());
        Long seen = TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForObject("select count(*) from held_bill_line where held_bill_id::text = ?", Long.class, idA));
        assertThat(seen).isZero(); // row-level security hides A's rows even to a direct query

        // No token is 401 on every endpoint.
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + idA)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).contentType(JSON).content(okA)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + idA + "/discard").header("If-Match", "\"0\"")).andExpect(status().isUnauthorized());

        // OWNER (above), BRANCH_MANAGER, PHARMACIST and BILLING_OPERATOR can view and manage (PAGES.md: OW BM PH BO).
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String bearer = staff(a, role, booksA.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/" + idA).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(okA)).andExpect(status().isCreated());
        }
        // Everyone else is refused on every endpoint, and the refused calls change nothing.
        for (String role : new String[] { "ACCOUNTANT", "INVENTORY_MANAGER" }) {
            String bearer = staff(a, role, booksA.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + idA).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(JSON).content(okA)).andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/" + idA + "/discard").header("Authorization", bearer).header("If-Match", "\"0\""))
                    .andExpect(status().isForbidden());
        }
        call(get(BASE + "/" + idA), a).andExpect(jsonPath("$.status").value("HELD"));
        assertThat(jdbcCount(a, "select count(*) from held_bill")).isEqualTo(5); // 1 + key + 3 roles
        assertThat(idB).isNotEqualTo(idA);
    }

    // ---------------------------------------------------------------- helpers

    /** INV-17: a held bill and a manual hold lower what is available; over-reservation is flagged; discard releases; permissions and tenants. */
    @Test
    void heldBillsAndManualHoldsReserveStockAndDiscardReleasesIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "held-resv", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250", true);
        UUID batch = batch(owner, books.branch(), amox, "R-1");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 20, now(), now())", batch, owner.tenantId(), books.branch()));
        String url = "/api/v1/stock-reservations";
        String avail = url + "/availability/" + amox + "?branchId=" + books.branch();
        call(get(avail), owner).andExpect(jsonPath("$.onHand").value("20")).andExpect(jsonPath("$.reserved").value("0")).andExpect(jsonPath("$.available").value("20"));

        // A manual hold of 5.
        String manualBody = "{\"branchId\":\"%s\",\"itemId\":\"%s\",\"qty\":\"5\",\"reference\":\"Phone order, Asha\"}".formatted(books.branch(), amox);
        String key = UUID.randomUUID().toString();
        String made = call(post(url).contentType(JSON).header("Idempotency-Key", key).content(manualBody), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("MANUAL")).andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.available").value("15")).andReturn().getResponse().getContentAsString();
        String manualId = JsonPath.read(made, "$.id");
        long manualVersion = ((Number) JsonPath.read(made, "$.version")).longValue();
        call(post(url).contentType(JSON).header("Idempotency-Key", key).content(manualBody), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(manualId));
        assertThat(jdbcCount(owner, "select count(*) from stock_reservation")).isEqualTo(1);

        // A held bill of 10 + 1 free claims 11 more: 4 left.
        String heldId = holdAs(owner, "{\"branchId\":\"%s\",\"label\":\"Counter 1\",\"lines\":[%s]}".formatted(books.branch(), line(amox, batch, "10", "1", null, null, null)));
        call(get(avail), owner).andExpect(jsonPath("$.reserved").value("16")).andExpect(jsonPath("$.available").value("4"));
        // A manual hold beyond what is available is refused and writes nothing.
        call(post(url).contentType(JSON).content(manualBody.replace("\"5\"", "\"5\"")), owner).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVENTORY_RESERVATION_EXCEEDS_AVAILABLE"));
        assertThat(jdbcCount(owner, "select count(*) from stock_reservation")).isEqualTo(2);
        // A second held bill claims more than is left: recorded, and flagged over-reserved.
        String heldId2 = holdAs(owner, "{\"branchId\":\"%s\",\"label\":\"Counter 2\",\"lines\":[%s]}".formatted(books.branch(), line(amox, batch, "7", null, null, null, null)));
        call(get(url + "/availability"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].available").value("-3")).andExpect(jsonPath("$.items[0].overReserved").value(true))
                .andExpect(jsonPath("$.items[0].claims").value(3));
        call(get(url + "?sourceType=HELD_BILL"), owner).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].overReserved").value(true));
        call(get(url), owner).andExpect(jsonPath("$.activeCount").value(3));

        // Discarding a held bill releases its claim; a held bill's claim can't be released by hand, a manual one can.
        discard(owner, heldId2, 0).andExpect(status().isOk());
        call(get(url + "?status=RELEASED"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].releaseReason").value("Held bill discarded"));
        String heldClaim = JsonPath.read(call(get(url + "?sourceType=HELD_BILL&status=ACTIVE"), owner).andReturn().getResponse().getContentAsString(), "$.items[0].id");
        call(post(url + "/" + heldClaim + "/release").contentType(JSON).header("If-Match", "\"0\"").content("{\"reason\":\"Not needed\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_RESERVATION_NOT_MANUAL"));
        call(post(url + "/" + manualId + "/release").contentType(JSON).header("If-Match", "\"" + manualVersion + "\"").content("{\"reason\":\"no\"}"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_RESERVATION_REASON_INVALID"));
        call(post(url + "/" + manualId + "/release").contentType(JSON).header("If-Match", "\"9\"").content("{\"reason\":\"Customer cancelled\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(url + "/" + manualId + "/release").contentType(JSON).header("If-Match", "\"" + manualVersion + "\"").content("{\"reason\":\"Customer cancelled\"}"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));
        call(post(url + "/" + manualId + "/release").contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"Again\"}"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_RESERVATION_NOT_ACTIVE"));
        call(get(avail), owner).andExpect(jsonPath("$.reserved").value("11")).andExpect(jsonPath("$.available").value("9"));
        assertThat(jdbcCount(owner, "select count(*) from audit_log where entity_type = 'STOCK_RESERVATION'")).isGreaterThanOrEqualTo(2);

        // Validation.
        call(post(url).contentType(JSON).content("{\"branchId\":\"%s\",\"itemId\":\"%s\",\"qty\":\"0\"}".formatted(books.branch(), amox)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_RESERVATION_QTY_INVALID"));
        call(post(url).contentType(JSON).content("{\"branchId\":\"%s\",\"itemId\":\"%s\",\"qty\":\"1\",\"expiresOn\":\"2020-01-01\"}".formatted(books.branch(), amox)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_RESERVATION_EXPIRY_INVALID"));
        call(get(url + "?status=NOPE"), owner).andExpect(status().isBadRequest());
        call(get(url + "?q=a"), owner).andExpect(status().isBadRequest());

        // Another business sees nothing and can't reach this one's medicine; the wrong roles are refused.
        SignedUp other = CrossTenantSupport.signUp(mvc, "held-resv2", "items-terms");
        Books otherBooks = books(other);
        call(get(url), other).andExpect(jsonPath("$.totalItems").value(0));
        call(get(url + "/availability/" + amox + "?branchId=" + otherBooks.branch()), other).andExpect(status().isNotFound());
        call(post(url + "/" + manualId + "/release").contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"Not yours\"}"), other).andExpect(status().isNotFound());
        String operator = staff(owner, "BILLING_OPERATOR", books.branch());
        mvc.perform(get(url).header("Authorization", operator)).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions hold(SignedUp who, String json) throws Exception {
        return call(post(BASE).contentType(JSON).content(json), who);
    }

    /** Holds a bill (must succeed) and returns its id. */
    private String holdAs(SignedUp who, String json) throws Exception {
        String res = hold(who, json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private ResultActions discard(SignedUp who, String id, long version) throws Exception {
        return call(post(BASE + "/" + id + "/discard").header("If-Match", "\"" + version + "\""), who);
    }

    private static String line(UUID item, UUID batch, String qty, String free, String mrp, String rate, String discount) {
        StringBuilder sb = new StringBuilder("{\"itemId\":\"").append(item).append("\",\"qty\":\"").append(qty).append('"');
        if (batch != null) {
            sb.append(",\"batchId\":\"").append(batch).append('"');
        }
        if (free != null) {
            sb.append(",\"freeQty\":\"").append(free).append('"');
        }
        if (mrp != null) {
            sb.append(",\"mrp\":\"").append(mrp).append('"');
        }
        if (rate != null) {
            sb.append(",\"rate\":\"").append(rate).append('"');
        }
        if (discount != null) {
            sb.append(",\"discountPct\":\"").append(discount).append('"');
        }
        return sb.append('}').toString();
    }

    private Integer jdbcCount(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7());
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

    private UUID batch(SignedUp who, UUID branch, UUID item, String batchNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date + 365, 20, 'ACTIVE', now(), now())""", id, who.tenantId(), branch, item,
                batchNo));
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
