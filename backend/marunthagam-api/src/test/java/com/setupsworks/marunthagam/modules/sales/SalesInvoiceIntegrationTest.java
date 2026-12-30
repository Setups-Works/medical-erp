package com.setupsworks.marunthagam.modules.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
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
 * Sales invoice list (/sales/invoices, POS-20) on PostgreSQL 17: the shape, every filter, paging, the summary of the
 * whole filtered set, India-day boundaries, validation, another tenant's data and the permission matrix. Invoices are
 * inserted directly because nothing creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesInvoiceIntegrationTest {

    private static final String BASE = "/api/v1/sales/invoices";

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

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void listShapeFiltersPagingSummaryAndOrder() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sinvown", "items-terms");
        Books books = books(owner);
        UUID ravi = party(owner, "CUSTOMER", "Ravi Stores", "33ABCDE1234F1Z5");
        UUID shop = party(owner, "RETAILER", "Sri Medicals", null);
        // main shop: April posted to Ravi (3 lines), May posted walk-in, June cancelled to Ravi;
        // second branch: May posted to Sri Medicals; plus a draft that must never show.
        UUID apr = invoice(owner, books, books.branch(), ravi, "Ravi Stores", "33ABCDE1234F1Z5", "INV/1", "2026-04-10",
                "POSTED", "1000", "950", "47.5", "0.5", "998");
        UUID may = invoice(owner, books, books.branch(), null, null, null, "INV/2", "2026-05-10", "POSTED", "200",
                "180", "9", "0", "189");
        UUID jun = invoice(owner, books, books.branch(), ravi, "Ravi Stores", "33ABCDE1234F1Z5", "INV/3", "2026-06-10",
                "CANCELLED", "300", "300", "15", "0", "315");
        UUID betaMay = invoice(owner, books, books.branch2(), shop, "Sri Medicals", null, "INV/4", "2026-05-10",
                "POSTED", "400", "380", "19", "-1", "398");
        invoice(owner, books, books.branch(), null, "Draft Person", null, "INV/5", "2026-06-11", "DRAFT", "10", "10",
                "0", "0", "10");
        line(owner, books.branch(), apr, 1);
        line(owner, books.branch(), apr, 2);
        line(owner, books.branch(), apr, 3);

        // Everything: drafts never show, cancelled does; newest invoice date first.
        String all = call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.totalPages").value(1)).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(25)).andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].id").value(jun.toString()))
                .andExpect(jsonPath("$.items[3].id").value(apr.toString()))
                // Summary over everything: 4 listed, net = 998 + 189 + 398 (the cancelled 315 is left out), 1 cancelled.
                .andExpect(jsonPath("$.summary.invoiceCount").value(4))
                .andExpect(jsonPath("$.summary.netTotal").value("1585.0000"))
                .andExpect(jsonPath("$.summary.cancelledCount").value(1))
                .andExpect(jsonPath("$.actions.length()").value(3))
                .andExpect(jsonPath("$.actions[0].key").value("REPRINT"))
                .andExpect(jsonPath("$.actions[0].available").value(true))
                .andExpect(jsonPath("$.actions[1].key").value("SHARE"))
                .andExpect(jsonPath("$.actions[2].key").value("CANCEL"))
                .andExpect(jsonPath("$.actions[2].reason").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        // The two May invoices tie on date: the higher id comes first (ids made in the same millisecond don't
        // always sort in creation order, so the expected order is read from the ids themselves).
        boolean shopFirst = betaMay.toString().compareTo(may.toString()) > 0;
        org.assertj.core.api.Assertions.assertThat(JsonPath.<String>read(all, "$.items[1].id"))
                .isEqualTo((shopFirst ? betaMay : may).toString());
        org.assertj.core.api.Assertions.assertThat(JsonPath.<String>read(all, "$.items[2].id"))
                .isEqualTo((shopFirst ? may : betaMay).toString());

        // Sale type: only the wholesale invoice, with its own summary; anything else is a 400.
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update sales_invoice set sale_type = 'WHOLESALE' where id = ?", betaMay));
        call(get(BASE).param("saleType", "wholesale"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(betaMay.toString()))
                .andExpect(jsonPath("$.items[0].saleType").value("WHOLESALE"))
                .andExpect(jsonPath("$.summary.netTotal").value("398.0000"));
        call(get(BASE).param("saleType", "RETAIL"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE).param("saleType", "EXPORT"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_TYPE_INVALID"));

        // The whole shape of one item, money as 4-decimal text, tax = cgst + sgst + igst + cess.
        call(get(BASE).param("q", "INV/1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(apr.toString()))
                .andExpect(jsonPath("$.items[0].docNo").value("INV/1"))
                .andExpect(jsonPath("$.items[0].docDate").value("2026-04-10"))
                .andExpect(jsonPath("$.items[0].branchId").value(books.branch().toString()))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].customerName").value("Ravi Stores"))
                .andExpect(jsonPath("$.items[0].customerGstin").value("33ABCDE1234F1Z5"))
                .andExpect(jsonPath("$.items[0].partyId").value(ravi.toString()))
                .andExpect(jsonPath("$.items[0].status").value("POSTED"))
                .andExpect(jsonPath("$.items[0].lineCount").value(3))
                .andExpect(jsonPath("$.items[0].gross").value("1000.0000"))
                .andExpect(jsonPath("$.items[0].discount").value("50.0000"))
                .andExpect(jsonPath("$.items[0].taxable").value("950.0000"))
                .andExpect(jsonPath("$.items[0].tax").value("47.5000"))
                .andExpect(jsonPath("$.items[0].roundOff").value("0.5000"))
                .andExpect(jsonPath("$.items[0].net").value("998.0000"))
                .andExpect(jsonPath("$.items[0].postedAt").isNotEmpty());
        // A walk-in has no party, no name and no lines.
        call(get(BASE).param("q", "INV/2"), owner).andExpect(jsonPath("$.items[0].partyId").value((Object) null))
                .andExpect(jsonPath("$.items[0].customerName").value((Object) null))
                .andExpect(jsonPath("$.items[0].lineCount").value(0));
        // A negative round-off is kept.
        call(get(BASE).param("q", "INV/4"), owner).andExpect(jsonPath("$.items[0].roundOff").value("-1.0000"));

        // Status, any case; the summary follows the filter. DRAFT is not a status of this list.
        call(get(BASE).param("status", "posted"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.summary.invoiceCount").value(3))
                .andExpect(jsonPath("$.summary.netTotal").value("1585.0000"))
                .andExpect(jsonPath("$.summary.cancelledCount").value(0));
        call(get(BASE).param("status", "Cancelled"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(jun.toString()))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"))
                .andExpect(jsonPath("$.summary.cancelledCount").value(1));
        call(get(BASE).param("status", "ALL"), owner).andExpect(jsonPath("$.totalItems").value(4));
        // Customer, branch.
        call(get(BASE).param("partyId", ravi.toString()), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.summary.netTotal").value("998.0000"));
        call(get(BASE).param("branchId", books.branch2().toString()), owner)
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(betaMay.toString()));
        call(get(BASE).param("branchId", books.branch2().toString()).param("partyId", ravi.toString()), owner)
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.summary.invoiceCount").value(0))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"));
        // Dates (inclusive, on the invoice date).
        call(get(BASE).param("from", "2026-05-10").param("to", "2026-05-10"), owner)
                .andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE).param("from", "2026-05-11"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE).param("to", "2026-04-30"), owner).andExpect(jsonPath("$.totalItems").value(1));
        // Search: number, customer name (also a party's own name when the invoice holds none), GSTIN; any case;
        // wildcards are literal.
        call(get(BASE).param("q", "inv/3"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(jun.toString()));
        call(get(BASE).param("q", "RAVI sto"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE).param("q", "33abcde1234f1z5"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE).param("q", "sri med"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE).param("q", "Draft Person"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE).param("q", "  zz  "), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Paging: the summary and totalItems cover the whole filtered set, not the page.
        call(get(BASE).param("size", "3"), owner).andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.summary.netTotal").value("1585.0000"));
        call(get(BASE).param("size", "3").param("page", "1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(apr.toString()));
        call(get(BASE).param("size", "3").param("page", "9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(4));
    }

    @Test
    void dateFilterUsesTheInvoiceDateSoAnIndiaMidnightBillStaysOnItsOwnDay() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sinvist", "items-terms");
        Books books = books(owner);
        // Billed at 00:15 IST on 11 May (= 18:45 UTC on 10 May): the invoice date is 11 May, whatever UTC says.
        UUID late = invoice(owner, books, books.branch(), null, null, null, "INV/1", "2026-05-11", "POSTED", "10",
                "10", "0", "0", "10", Instant.parse("2026-05-10T18:45:00Z"));
        // Billed at 23:45 IST on 10 May (= 18:15 UTC on 10 May).
        UUID early = invoice(owner, books, books.branch(), null, null, null, "INV/2", "2026-05-10", "POSTED", "10",
                "10", "0", "0", "10", Instant.parse("2026-05-10T18:15:00Z"));
        call(get(BASE).param("from", "2026-05-10").param("to", "2026-05-10"), owner)
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(early.toString()));
        call(get(BASE).param("from", "2026-05-11").param("to", "2026-05-11"), owner)
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(late.toString()));
        call(get(BASE).param("from", "2026-05-10").param("to", "2026-05-11"), owner)
                .andExpect(jsonPath("$.totalItems").value(2));
    }

    @Test
    void badInputIsAReadableErrorAndAnEmptyTenantIsAnEmptyPage() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sinvbad", "items-terms");
        call(get(BASE).param("q", "a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_SEARCH_TOO_SHORT"));
        call(get(BASE).param("status", "DRAFT"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_STATUS_INVALID"));
        call(get(BASE).param("status", "SHIPPED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_STATUS_INVALID"));
        call(get(BASE).param("from", "2026-05-02").param("to", "2026-05-01"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_DATE_RANGE_INVALID"));
        // One day over the configured longest period (366 days).
        call(get(BASE).param("from", "2026-01-01").param("to", "2027-01-02"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_DATE_RANGE_INVALID"));
        call(get(BASE).param("from", "2026-01-01").param("to", "2027-01-01"), owner).andExpect(status().isOk());
        call(get(BASE).param("from", "01-05-2026"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("size", "0"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("size", "101"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("page", "-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("partyId", "not-a-uuid"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("branchId", UUID.randomUUID().toString()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_BRANCH_NOT_FOUND"));
        call(get(BASE).param("partyId", UUID.randomUUID().toString()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_CUSTOMER_NOT_FOUND"));
        // A supplier is not a customer an invoice is made out to.
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors", null);
        call(get(BASE).param("partyId", supplier.toString()), owner).andExpect(status().isNotFound());
        // Nothing exists: an empty page with an honest summary, not an error.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.summary.invoiceCount").value(0))
                .andExpect(jsonPath("$.summary.netTotal").value("0.0000"));
    }

    @Test
    void anotherTenantNeverSeesTheInvoices() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sinva", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "sinvb", "items-terms");
        Books books = books(a);
        UUID customer = party(a, "CUSTOMER", "Ravi Stores", null);
        invoice(a, books, books.branch(), customer, "Ravi Stores", null, "INV/1", "2026-04-10", "POSTED", "10", "10",
                "0", "0", "10");

        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.summary.netTotal").value("10.0000"));
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.summary.netTotal").value("0.0000"));
        // Another tenant's branch or customer does not exist for this tenant: 404, never a leak.
        call(get(BASE).param("partyId", customer.toString()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_CUSTOMER_NOT_FOUND"));
        call(get(BASE).param("branchId", books.branch().toString()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_BRANCH_NOT_FOUND"));
        call(get(BASE).param("q", "Ravi"), b).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void permissionMatrix() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sinvperm", "items-terms");
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        call(get(BASE), owner).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            mvc.perform(get(BASE).header("Authorization", staffBearer(owner, role))).andExpect(status().isOk());
        }
        mvc.perform(get(BASE).header("Authorization", staffBearer(owner, "INVENTORY_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
    }

    @Test
    void detailShowsHeaderCustomerLinesTotalsAndEtag() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sdetown", "items-terms");
        Books books = books(owner);
        UUID ravi = party(owner, "CUSTOMER", "Ravi Stores", "33ABCDE1234F1Z5");
        UUID inv = invoice(owner, books, books.branch(), ravi, "Ravi Stores", "33ABCDE1234F1Z5", "INV/D1",
                "2026-04-10", "POSTED", "1000", "950", "47.5", "0.5", "998");
        // Entered out of order: the lines still come back by line number.
        line(owner, books.branch(), inv, 2);
        line(owner, books.branch(), inv, 1);

        call(get(BASE + "/" + inv), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.id").value(inv.toString())).andExpect(jsonPath("$.docNo").value("INV/D1"))
                .andExpect(jsonPath("$.docDate").value("2026-04-10"))
                .andExpect(jsonPath("$.branchId").value(books.branch().toString()))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.companyId").value(books.company().toString()))
                .andExpect(jsonPath("$.companyName").value("Test Medicals"))
                .andExpect(jsonPath("$.status").value("POSTED")).andExpect(jsonPath("$.saleType").value("RETAIL"))
                .andExpect(jsonPath("$.customer.partyId").value(ravi.toString()))
                .andExpect(jsonPath("$.customer.name").value("Ravi Stores"))
                .andExpect(jsonPath("$.customer.gstin").value("33ABCDE1234F1Z5"))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[1].lineNo").value(2))
                .andExpect(jsonPath("$.lines[0].itemName").value("Test tablet 1"))
                .andExpect(jsonPath("$.lines[0].qty").value("1.0000"))
                .andExpect(jsonPath("$.lines[0].freeQty").value("0.0000"))
                .andExpect(jsonPath("$.lines[0].mrp").value((Object) null))
                .andExpect(jsonPath("$.lines[0].batchNo").value((Object) null))
                .andExpect(jsonPath("$.lines[0].rate").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].gstRate").value("5.0000"))
                .andExpect(jsonPath("$.lines[0].taxable").value("10.0000"))
                .andExpect(jsonPath("$.lines[0].lineTotal").value("10.5000"))
                .andExpect(jsonPath("$.totals.gross").value("1000.0000"))
                .andExpect(jsonPath("$.totals.discount").value("50.0000"))
                .andExpect(jsonPath("$.totals.taxable").value("950.0000"))
                .andExpect(jsonPath("$.totals.cgst").value("23.7500"))
                .andExpect(jsonPath("$.totals.sgst").value("23.7500"))
                .andExpect(jsonPath("$.totals.igst").value("0.0000"))
                .andExpect(jsonPath("$.totals.cess").value("0.0000"))
                .andExpect(jsonPath("$.totals.tax").value("47.5000"))
                .andExpect(jsonPath("$.totals.roundOff").value("0.5000"))
                .andExpect(jsonPath("$.totals.net").value("998.0000"))
                .andExpect(jsonPath("$.postedAt").isNotEmpty()).andExpect(jsonPath("$.cancelledAt").value((Object) null))
                .andExpect(jsonPath("$.cancelReason").value((Object) null)).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.actions.length()").value(4))
                .andExpect(jsonPath("$.actions[0].key").value("REPRINT"))
                .andExpect(jsonPath("$.actions[1].key").value("SHARE_WHATSAPP"))
                .andExpect(jsonPath("$.actions[2].key").value("SHARE_SMS"))
                .andExpect(jsonPath("$.actions[3].key").value("CANCEL"))
                .andExpect(jsonPath("$.actions[3].available").value(true))
                .andExpect(jsonPath("$.actions[3].reason").isNotEmpty());
    }

    @Test
    void detailOfAWalkInAndACancelledInvoice() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sdetcan", "items-terms");
        Books books = books(owner);
        UUID walkIn = invoice(owner, books, books.branch(), null, null, null, "INV/W1", "2026-05-10", "POSTED", "200",
                "180", "9", "0", "189");
        UUID cancelled = invoice(owner, books, books.branch(), null, "Asha", null, "INV/C1", "2026-06-10",
                "CANCELLED", "300", "300", "15", "0", "315");
        call(get(BASE + "/" + walkIn), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.partyId").value((Object) null))
                .andExpect(jsonPath("$.customer.name").value((Object) null))
                .andExpect(jsonPath("$.lines.length()").value(0));
        call(get(BASE + "/" + cancelled), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.customer.name").value("Asha"))
                .andExpect(jsonPath("$.cancelReason").value("Returned by the customer"))
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty());
    }

    @Test
    void detailDraftUnknownAndMalformedIdsAndAnotherTenantsInvoice() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sdeta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "sdetb", "items-terms");
        Books books = books(a);
        UUID posted = invoice(a, books, books.branch(), null, null, null, "INV/X1", "2026-05-10", "POSTED", "10",
                "10", "0", "0", "10");
        UUID draft = invoice(a, books, books.branch(), null, null, null, "INV/X2", "2026-05-11", "DRAFT", "10", "10",
                "0", "0", "10");
        call(get(BASE + "/" + draft), a).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_INVOICE_NOT_FOUND"));
        call(get(BASE + "/" + UUID.randomUUID()), a).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_INVOICE_NOT_FOUND"));
        call(get(BASE + "/not-a-uuid"), a).andExpect(status().isBadRequest());
        // Cross tenant: tenant B asking for tenant A's real invoice gets the same 404 as for an unknown id.
        call(get(BASE + "/" + posted), a).andExpect(status().isOk());
        call(get(BASE + "/" + posted), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_INVOICE_NOT_FOUND"));
    }

    @Test
    void detailPermissionMatrix() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sdetperm", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, books.branch(), null, null, null, "INV/P1", "2026-05-10", "POSTED", "10",
                "10", "0", "0", "10");
        String url = BASE + "/" + inv;
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            mvc.perform(get(url).header("Authorization", staffBearer(owner, role))).andExpect(status().isOk());
        }
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "INVENTORY_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now()),
                           (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company(), books.branch2(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String type, String name, String gstin) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, gstin, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, gstin, now, now));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID branch, UUID party, String customerName, String gstin,
            String docNo, String date, String status, String gross, String taxable, String tax, String roundOff,
            String net) {
        return invoice(who, books, branch, party, customerName, gstin, docNo, date, status, gross, taxable, tax,
                roundOff, net, Instant.now());
    }

    /**
     * One invoice header. Discount = gross - taxable; the tax is all put in cgst + sgst halves; money in text so the
     * test reads like the bill. Cancelled and draft invoices get the columns their CHECKs need.
     */
    private UUID invoice(SignedUp who, Books books, UUID branch, UUID party, String customerName, String gstin,
            String docNo, String date, String status, String gross, String taxable, String tax, String roundOff,
            String net, Instant postedAt) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, customer_gstin, status, gross_total, discount_total, taxable_total, cgst_total,
                    sgst_total, round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?, ?::numeric, ?::numeric - ?::numeric, ?::numeric,
                    ?::numeric / 2, ?::numeric / 2, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, party, customerName, gstin,
                status, gross, gross, taxable, taxable, tax, tax, roundOff, net,
                draft ? null : Timestamp.from(postedAt), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
    }

    /** A line needs an item; one synthetic medicine per call is enough for counting lines. */
    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID item = Uuids.v7();
            jdbc.update("""
                    insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                    values (?, ?, ?, ?, '3004', true, now(), now())""", item, who.tenantId(),
                    "SI" + lineNo + "-" + item.toString().substring(0, 6), "Test tablet " + lineNo);
            return jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate,
                        gst_rate, taxable, line_total, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, 1, 10, 5, 10, 10.5, now(), now())""", Uuids.v7(), who.tenantId(),
                    branch, invoice, lineNo, item, "Test tablet " + lineNo);
        });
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
