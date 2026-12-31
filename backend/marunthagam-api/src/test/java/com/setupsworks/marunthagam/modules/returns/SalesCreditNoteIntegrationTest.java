package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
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
 * Sales credit notes, the list (/sales/credit-notes, RET-02) on PostgreSQL 17: list / filter / page / summary / detail,
 * the options, every validation, the database CHECKs, permissions and another tenant's data. There is no create
 * endpoint (no posted sales return exists yet), so notes are inserted with SQL under the tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesCreditNoteIntegrationTest {

    private static final String BASE = "/api/v1/sales-credit-notes";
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

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void anEmptyTenantSeesAnEmptyListWithWhatIsDoneWhere() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "scn-empty", "items-terms");
        books(owner);
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.summary.noteCount").value(0))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"))
                .andExpect(jsonPath("$.summary.draftCount").value(0))
                .andExpect(jsonPath("$.actions.length()").value(5))
                .andExpect(jsonPath("$.actions[0].key").value("NEW_CREDIT_NOTE"))
                .andExpect(jsonPath("$.actions[0].available").value(false))
                .andExpect(jsonPath("$.actions[0].reason").isNotEmpty())
                .andExpect(jsonPath("$.actions[1].key").value("REFUND"))
                .andExpect(jsonPath("$.actions[1].available").value(false))
                .andExpect(jsonPath("$.actions[4].key").value("PRINT"))
                .andExpect(jsonPath("$.actions[4].available").value(true));
    }

    @Test
    void aPostedNoteIsPrintedWithCopyNumbersAndARetryMakesNoSecondCopy() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "scn-print", "items-terms");
        Books books = books(owner);
        UUID asha = party(owner, "Asha Customer", "CUSTOMER");
        UUID invoice = invoice(owner, books, asha, "INV/0001");
        UUID salesReturn = salesReturn(owner, books, "SR/0001", invoice, asha);
        UUID note = insertNote(owner, books, "CN/0001", LocalDate.now(), asha, null, salesReturn, invoice, "REFUND",
                "POSTED", null);
        UUID item = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into item (id, tenant_id, name, created_at, updated_at) values (?, ?, 'Sample Tablet', now(), now())""",
                    item, owner.tenantId());
            jdbc.update("""
                    insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city,
                                               created_at, updated_at)
                    values (?, ?, ?, (select code from lookup_option where list_code = 'party_address_type' limit 1),
                            '5 Sample Road', '600002', '33', 'Chennai', now(), now())""",
                    Uuids.v7(), owner.tenantId(), asha);
            return jdbc.update("""
                    insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, item_id, item_name,
                                                   batch_no, qty, rate, gst_rate, taxable, cgst, sgst, line_total,
                                                   created_at, updated_at)
                    values (?, ?, ?, ?, 1, ?, 'Sample Tablet', 'B1', 2, 50, 12, 100, 6, 6, 112, now(), now())""",
                    Uuids.v7(), owner.tenantId(), books.branch(), salesReturn, item);
        });
        String print = BASE + "/" + note + "/print";
        call(get(print), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.note.creditNoteNo").value("CN/0001"))
                .andExpect(jsonPath("$.note.invoice.docNo").value("INV/0001"))
                .andExpect(jsonPath("$.supplier.companyName").value("Test Medicals"))
                .andExpect(jsonPath("$.supplier.address").value("1 Test Street, Chennai, 600001"))
                .andExpect(jsonPath("$.customerAddress").value("5 Sample Road, Chennai, 600002"))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].itemName").value("Sample Tablet"))
                .andExpect(jsonPath("$.lines[0].gstRate").value("12.0000"))
                .andExpect(jsonPath("$.lines[0].total").value("112.0000"))
                .andExpect(jsonPath("$.practice").value(false))
                .andExpect(jsonPath("$.printCount").value(0)).andExpect(jsonPath("$.nextCopyNo").value(1));

        String prints = BASE + "/" + note + "/prints";
        String key = UUID.randomUUID().toString();
        call(post(prints).header("Idempotency-Key", key), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.copy.copyNo").value(1)).andExpect(jsonPath("$.copy.duplicate").value(false));
        call(post(prints).header("Idempotency-Key", key), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.replayed").value(true)).andExpect(jsonPath("$.printCount").value(1));
        call(post(prints), owner).andExpect(status().isCreated()).andExpect(jsonPath("$.copy.copyNo").value(2))
                .andExpect(jsonPath("$.copy.duplicate").value(true));
        call(get(print), owner).andExpect(jsonPath("$.printCount").value(2))
                .andExpect(jsonPath("$.history[0].copyNo").value(2)).andExpect(jsonPath("$.history.length()").value(2));

        UUID other = insertNote(owner, books, "CN/0002", LocalDate.now(), asha, null, null, null, "REFUND", "POSTED", null);
        call(post(BASE + "/" + other + "/prints").header("Idempotency-Key", key), owner).andExpect(status().isConflict());
        // The log can't be rewritten, and a draft is not paper.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update sales_credit_note_print_log set copy_no = 9")))
                .isInstanceOf(DataIntegrityViolationException.class);
        UUID draft = insertNote(owner, books, "CN/0003", LocalDate.now(), asha, null, null, null, null, "DRAFT", null);
        call(get(BASE + "/" + draft + "/print"), owner).andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_NOT_POSTED"));
        call(post(BASE + "/" + draft + "/prints"), owner).andExpect(status().is(422));

        // Another business gets the same 404 as for a note that never existed; a biller may not print.
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "scn-print-b", "items-terms");
        books(stranger);
        call(get(print), stranger).andExpect(status().isNotFound());
        call(post(prints), stranger).andExpect(status().isNotFound());
        String biller = staff(owner, "BILLING_OPERATOR", books.branch());
        mvc.perform(get(print).header("Authorization", biller)).andExpect(status().isForbidden());
        mvc.perform(post(prints).header("Authorization", biller)).andExpect(status().isForbidden());
        mvc.perform(get(print)).andExpect(status().isUnauthorized());
    }

    @Test
    void listFilterPageSummaryAndDetail() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "scn-main", "items-terms");
        Books books = books(owner);
        UUID asha = party(owner, "Asha Customer", "CUSTOMER");
        UUID invoice = invoice(owner, books, asha, "INV/0001");
        UUID salesReturn = salesReturn(owner, books, "SR/0001", invoice, asha);
        LocalDate today = LocalDate.now();

        UUID posted = insertNote(owner, books, "CN/0001", today.minusDays(3), asha, null, salesReturn, invoice,
                "REFUND", "POSTED", "Goods returned");
        UUID draft = insertNote(owner, books, "CN/0002", today.minusDays(1), null, "Ravi Walk-in", null, null, null,
                "DRAFT", null);
        UUID cancelled = insertNote(owner, books, "CN/0003", today.minusDays(10), asha, null, null, null,
                "ADJUST_OUTSTANDING", "CANCELLED", null);

        // List: newest note date first; a walk-in shows the typed name, a named customer the party; links are plain.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].id").value(draft.toString()))
                .andExpect(jsonPath("$.items[0].customerName").value("Ravi Walk-in"))
                .andExpect(jsonPath("$.items[0].partyId").doesNotExist())
                .andExpect(jsonPath("$.items[0].salesReturnNo").doesNotExist())
                .andExpect(jsonPath("$.items[0].settleMode").doesNotExist())
                .andExpect(jsonPath("$.items[1].id").value(posted.toString()))
                .andExpect(jsonPath("$.items[1].creditNoteNo").value("CN/0001"))
                .andExpect(jsonPath("$.items[1].customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.items[1].salesReturnNo").value("SR/0001"))
                .andExpect(jsonPath("$.items[1].salesInvoiceNo").value("INV/0001"))
                .andExpect(jsonPath("$.items[1].settleMode").value("REFUND"))
                .andExpect(jsonPath("$.items[1].settleLabel").value("Refund"))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[1].net").value("112.5000"))
                .andExpect(jsonPath("$.items[1].postedAt").exists())
                .andExpect(jsonPath("$.items[2].id").value(cancelled.toString()))
                // Summary: whole set; net counts POSTED only; one draft.
                .andExpect(jsonPath("$.summary.noteCount").value(3))
                .andExpect(jsonPath("$.summary.netTotal").value("112.5000"))
                .andExpect(jsonPath("$.summary.draftCount").value(1));

        // Filters: status, settlement, branch, customer, text (note no, customer name, return no), date range.
        call(get(BASE + "?status=POSTED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()))
                .andExpect(jsonPath("$.summary.draftCount").value(0));
        call(get(BASE + "?status=posted"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=DRAFT"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"))
                .andExpect(jsonPath("$.summary.draftCount").value(1));
        call(get(BASE + "?settleMode=REFUND"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?settleMode=ADJUST_OUTSTANDING"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(cancelled.toString()));
        call(get(BASE + "?settleMode=CARRY_FORWARD"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + books.branch()), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?partyId=" + asha), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=cn/0002"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=ASHA"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=walk-in"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=sr/0001"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(posted.toString()));
        // % and _ are plain letters in a search, not wildcards.
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?from=" + today.minusDays(4) + "&to=" + today.minusDays(2)), owner)
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(posted.toString()));

        // Paging.
        call(get(BASE + "?size=2&page=0"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(cancelled.toString()));
        call(get(BASE + "?size=2&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE + "?page=2147483647&size=100"), owner).andExpect(status().isBadRequest());

        // Detail: header, return and invoice links, totals (4 dp), settlement in words.
        call(get(BASE + "/" + posted), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.creditNoteNo").value("CN/0001"))
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.settleMode").value("REFUND"))
                .andExpect(jsonPath("$.settleLabel").value("Refund"))
                .andExpect(jsonPath("$.notes").value("Goods returned"))
                .andExpect(jsonPath("$.customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.customerGstin").value("33ABCDE1234F1Z5"))
                .andExpect(jsonPath("$.salesReturn.id").value(salesReturn.toString()))
                .andExpect(jsonPath("$.salesReturn.returnNo").value("SR/0001"))
                .andExpect(jsonPath("$.invoice.id").value(invoice.toString()))
                .andExpect(jsonPath("$.invoice.docNo").value("INV/0001"))
                .andExpect(jsonPath("$.taxableTotal").value("100.0000"))
                .andExpect(jsonPath("$.cgstTotal").value("6.0000"))
                .andExpect(jsonPath("$.roundOff").value("0.5000"))
                .andExpect(jsonPath("$.net").value("112.5000"))
                .andExpect(jsonPath("$.postedAt").exists());
        call(get(BASE + "/" + draft), owner).andExpect(jsonPath("$.invoice").doesNotExist())
                .andExpect(jsonPath("$.salesReturn").doesNotExist()).andExpect(jsonPath("$.settleMode").doesNotExist())
                .andExpect(jsonPath("$.postedAt").doesNotExist());
        call(get(BASE + "/" + cancelled), owner).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Cancelled for the test"));
        call(get(BASE + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_NOT_FOUND"));

        // A settlement that is no longer offered keeps its name on the notes that have it.
        jdbc.update("update lookup_option set active = false where list_code = 'credit_note_settle_mode' and code = 'REFUND'");
        try {
            call(get(BASE + "/" + posted), owner).andExpect(jsonPath("$.settleLabel").value("Refund"));
            call(get(BASE + "/options"), owner).andExpect(jsonPath("$.settleModes.length()").value(3));
        } finally {
            jdbc.update("update lookup_option set active = true where list_code = 'credit_note_settle_mode' and code = 'REFUND'");
        }

        // Options: the three statuses and the three settlements in order, with labels.
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.statuses.length()").value(3))
                .andExpect(jsonPath("$.settleModes.length()").value(4))
                .andExpect(jsonPath("$.settleModes[0].code").value("REFUND"))
                .andExpect(jsonPath("$.settleModes[1].label").value("Adjust against outstanding"))
                .andExpect(jsonPath("$.settleModes[2].code").value("CARRY_FORWARD"));
    }

    @Test
    void validationErrorsAreFriendlyProblems() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "scn-valid", "items-terms");
        books(owner);
        call(get(BASE + "?status=DONE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_STATUS_INVALID"));
        call(get(BASE + "?settleMode=GIFT"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID"));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?partyId=not-a-uuid"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?from=2026-13-40"), owner).andExpect(status().isBadRequest());
        // An unknown branch or customer is a 404, not an empty list.
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND"));
        call(get(BASE + "?partyId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND"));
        // A blank search, status or settlement is "no filter", not an error.
        call(get(BASE + "?q=%20%20&status=&settleMode="), owner).andExpect(status().isOk());
    }

    @Test
    void databaseRulesHoldEvenWhenTheApplicationIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "scn-db", "items-terms");
        Books books = books(owner);
        insertNote(owner, books, "CN/0100", LocalDate.now(), null, null, null, null, null, "DRAFT", null);

        // An unknown settlement or status, an empty number, a bad GSTIN, a blank note is refused.
        assertRejected(owner, insertSql("CN/0101", "'GIFT'", "DRAFT", "null", "null", "null", "null"), books);
        assertRejected(owner, insertSql("CN/0102", "null", "DONE", "null", "null", "null", "null"), books);
        assertRejected(owner, insertSql("   ", "null", "DRAFT", "null", "null", "null", "null"), books);
        assertRejected(owner, insertSql("CN/0103", "null", "DRAFT", "null", "null", "null", "'BAD'"), books);
        // POSTED needs posted_at and a settlement; CANCELLED needs both cancelled_at and a reason; DRAFT has none.
        assertRejected(owner, insertSql("CN/0104", "'REFUND'", "POSTED", "null", "null", "null", "null"), books);
        assertRejected(owner, insertSql("CN/0105", "null", "POSTED", "now()", "null", "null", "null"), books);
        assertRejected(owner, insertSql("CN/0106", "null", "CANCELLED", "null", "now()", "null", "null"), books);
        assertRejected(owner, insertSql("CN/0107", "null", "DRAFT", "now()", "null", "null", "null"), books);
        // The same number twice in a branch and year is refused.
        assertRejected(owner, insertSql("CN/0100", "null", "DRAFT", "null", "null", "null", "null"), books);
        // A negative amount is refused.
        assertRejected(owner, insertSql("CN/0108", "null", "DRAFT", "null", "null", "null", "null")
                .replace("created_at, updated_at)", "grand_total, created_at, updated_at)")
                .replace("now(), now())", "-1, now(), now())"), books);
        // A return or invoice that is not the tenant's own is refused.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date,
                                               sales_return_id, created_at, updated_at)
                values (?, ?, ?, ?, 'CN/0109', current_date, ?, now(), now())""",
                Uuids.v7(), owner.tenantId(), books.branch(), books.fy(), UUID.randomUUID())))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date,
                                               sales_invoice_id, created_at, updated_at)
                values (?, ?, ?, ?, 'CN/0110', current_date, ?, now(), now())""",
                Uuids.v7(), owner.tenantId(), books.branch(), books.fy(), UUID.randomUUID())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anotherTenantNeverSeesANoteAndTheListNeverLeaks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "scn-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "scn-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        UUID customerA = party(a, "Tenant A Customer", "CUSTOMER");
        UUID noteA = insertNote(a, booksA, "CN/0001", LocalDate.now(), customerA, null, null, null, "REFUND",
                "DRAFT", null);
        UUID noteB = insertNote(b, booksB, "CN/0001", LocalDate.now(), null, "B Walk-in", null, null, null, "DRAFT",
                null);

        // B can't read A's note: the same 404 as for an id that never existed.
        call(get(BASE + "/" + noteA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_CREDIT_NOTE_NOT_FOUND"));
        // The list shows only the caller's own notes; A's branch and customer ids are unknown to B (404).
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(noteB.toString()))
                .andExpect(jsonPath("$.summary.noteCount").value(1));
        call(get(BASE + "?partyId=" + customerA), b).andExpect(status().isNotFound());
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(status().isNotFound());
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?settleMode=REFUND"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(noteA.toString()));
    }

    @Test
    void permissionsViewAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "scn-perm", "items-terms");
        Books books = books(a);
        UUID id = insertNote(a, books, "CN/0001", LocalDate.now(), null, null, null, null, null, "DRAFT", null);

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/options")).andExpect(status().isUnauthorized());
        // The write verbs are not routed at all: a POST is refused, never accepted.
        call(post(BASE).contentType(JSON).content("{}"), a).andExpect(status().is4xxClientError());

        // OWNER, BRANCH_MANAGER and ACCOUNTANT (PAGES.md: OW BM AC) can see the notes.
        call(get(BASE), a).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "ACCOUNTANT" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isOk());
        }
        // Everyone else is refused, on every endpoint.
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR", "INVENTORY_MANAGER" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void assertRejected(SignedUp who, String sql, Books books) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql,
                Uuids.v7(), who.tenantId(), books.branch(), books.fy())))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** A sales_credit_note insert with the status columns spelled out so a test can break one rule at a time. */
    private static String insertSql(String noteNo, String settle, String status, String postedAt, String cancelledAt,
            String cancelReason, String gstin) {
        return """
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, settle_mode,
                                               status, posted_at, cancelled_at, cancel_reason, customer_gstin,
                                               created_at, updated_at)
                values (?, ?, ?, ?, '%s', current_date, %s, '%s', %s, %s, %s, %s, now(), now())"""
                .formatted(noteNo, settle, status, postedAt, cancelledAt, cancelReason, gstin);
    }

    private UUID insertNote(SignedUp who, Books books, String noteNo, LocalDate date, UUID party, String customerName,
            UUID salesReturn, UUID invoice, String settle, String status, String notes) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                                               customer_name, customer_gstin, sales_return_id, sales_invoice_id,
                                               settle_mode, notes, status, taxable_total, cgst_total, sgst_total,
                                               round_off, grand_total, posted_at, cancelled_at, cancel_reason,
                                               created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.fy(), noteNo, java.sql.Date.valueOf(date), party,
                customerName, party == null ? null : "33ABCDE1234F1Z5", salesReturn, invoice, settle, notes, status,
                posted ? new BigDecimal("100.0000") : BigDecimal.ZERO,
                posted ? new BigDecimal("6.0000") : BigDecimal.ZERO,
                posted ? new BigDecimal("6.0000") : BigDecimal.ZERO,
                posted ? new BigDecimal("0.5000") : BigDecimal.ZERO,
                posted ? new BigDecimal("112.5000") : BigDecimal.ZERO,
                posted ? now : null, cancelled ? now : null, cancelled ? "Cancelled for the test" : null, now, now));
        return id;
    }

    private UUID salesReturn(SignedUp who, Books books, String returnNo, UUID invoice, UUID party) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, sales_invoice_id,
                                          party_id, reason_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date, ?, ?, 'WRONG_ITEM', now(), now())""",
                id, who.tenantId(), books.branch(), books.fy(), returnNo, invoice, party));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID party, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                                           status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, current_date, ?, 'POSTED', 200, now(), now(), now())""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, party));
        return id;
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

    private UUID party(SignedUp who, String name, String type) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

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
