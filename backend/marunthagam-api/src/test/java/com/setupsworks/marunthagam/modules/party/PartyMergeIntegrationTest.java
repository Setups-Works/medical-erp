package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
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
 * Party merge (/api/v1/parties/merge, PTY-31) on PostgreSQL 17: the happy path for suppliers and for customers with
 * every module's records re-pointed and the totals unchanged to the paisa, every refusal, a merged party that stays
 * readable but can't change, cross-tenant isolation, permissions, opposite merges that do not deadlock, audit and the
 * database constraints. Rows are inserted directly. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyMergeIntegrationTest {

    private static final String BASE = "/api/v1/parties/merge";
    private static final String GSTIN_A = "27AAAAA0000A1Z5";
    private static final String GSTIN_B = "29AAAAA0000A1Z0";

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    SupplierLookup supplierLookup;

    @Autowired
    CustomerLookup customerLookup;

    @MockitoBean
    EmailSender emailSender;

    // ---------------------------------------------------------------- suppliers

    @Test
    void supplierMergeMovesEveryRecordAndKeepsTotals() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmsup", "items-terms");
        Books books = books(owner);
        UUID keep = party(owner, "SUPPLIER", "SK1", "Alpha Distributors", null);
        UUID dup = party(owner, "SUPPLIER", "SD1", "Alpha Distributors (old)", null);
        UUID itemA = item(owner, "Paracetamol 500");
        UUID itemB = item(owner, "Amoxicillin 250");
        invoice(owner, books, keep, "PI/1", "S-1", "1000.0000", "50.0000", "1050.0000", itemA);
        invoice(owner, books, dup, "PI/2", "S-2", "2000.1234", "100.0000", "2100.1234", itemA);
        UUID po = document(owner, "purchase_order", books, dup, "PO/1");
        UUID grn = document(owner, "goods_receipt", books, dup, "GRN/1");
        // Price lists: both have a rate for item A (the survivor's stays); only the duplicate has one for item B.
        rate(owner, keep, itemA, "10.0000");
        rate(owner, dup, itemA, "11.0000");
        rate(owner, dup, itemB, "12.0000");
        preferred(owner, itemA, 1, keep);
        preferred(owner, itemB, 1, dup);
        UUID ret = purchaseReturn(owner, books, dup, "PR/1");
        debitNote(owner, books, dup, ret, "DN/1");
        claim(owner, books, dup, "CL/1");
        licence(owner, keep, "11111111111111");
        licence(owner, dup, "11111111111111");
        licence(owner, dup, "22222222222222");
        BigDecimal before = postedTotal(owner, keep).add(postedTotal(owner, dup));
        assertThat(before).isEqualByComparingTo("3150.1234");

        call(get(BASE + "/preview?keepId=" + keep + "&mergeId=" + dup), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("SUPPLIER"))
                .andExpect(jsonPath("$.gstinDiffers").value(false))
                .andExpect(jsonPath("$.keep.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.fields[?(@.key=='name')].differs").value(true))
                .andExpect(jsonPath("$.links[?(@.key=='purchase_invoice')].mergeCount").value(1))
                .andExpect(jsonPath("$.links[?(@.key=='purchase_invoice')].keepCount").value(1))
                .andExpect(jsonPath("$.links[?(@.key=='supplier_item_rate')].mergeCount").value(2))
                .andExpect(jsonPath("$.links[?(@.key=='purchase_return')].mergeCount").value(1));
        // The preview changes nothing.
        assertThat(count(owner, "select count(*) from party where merged_into_id is not null")).isZero();

        merge(owner, keep, dup, 0, 0, false).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.kind").value("SUPPLIER"))
                .andExpect(jsonPath("$.mergedId").value(dup.toString()))
                .andExpect(jsonPath("$.survivor.id").value(keep.toString()))
                .andExpect(jsonPath("$.survivor.version").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='purchase_invoice')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='purchase_order')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='goods_receipt')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='supplier_item_rate')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='item_preferred_supplier')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='purchase_return')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='purchase_debit_note')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='supplier_claim')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='party_licence')].count").value(1));

        // Nothing points at the duplicate any more, except what is kept on purpose (the survivor's own rate / licence
        // won, so the duplicate's clashing rows stay on it).
        for (String table : List.of("purchase_invoice", "purchase_order", "goods_receipt", "purchase_return",
                "purchase_debit_note", "supplier_claim")) {
            assertThat(count(owner, "select count(*) from " + table + " where party_id = '" + dup + "'"))
                    .as(table).isZero();
        }
        assertThat(count(owner, "select count(*) from supplier_item_rate where party_id = '" + dup + "'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from supplier_item_rate where party_id = '" + keep + "'")).isEqualTo(2);
        assertThat(rateOf(owner, keep, itemA)).isEqualByComparingTo("10.0000");
        assertThat(count(owner, "select count(*) from item_preferred_supplier where party_id = '" + keep + "'")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from party_licence where party_id = '" + keep + "'")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from party_licence where party_id = '" + dup + "'")).isEqualTo(1);

        // The survivor's totals are the sum of both, to the paisa (4 decimals); nothing is counted twice.
        assertThat(postedTotal(owner, keep)).isEqualByComparingTo(before);
        assertThat(postedTotal(owner, dup)).isEqualByComparingTo("0");
        call(get("/api/v1/reports/purchase/suppliers/" + keep + "/invoices"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.invoiceCount").value(2))
                .andExpect(jsonPath("$.summary.grandTotal").value("3150.1234"));
        call(get("/api/v1/reports/purchase/suppliers/" + dup + "/invoices"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.invoiceCount").value(0))
                .andExpect(jsonPath("$.summary.grandTotal").value("0.0000"));
        assertThat(count(owner, "select count(*) from purchase_order where id = '" + po + "' and doc_no = 'PO/1'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from goods_receipt where id = '" + grn + "' and doc_no = 'GRN/1'")).isEqualTo(1);

        // The duplicate is kept as history: inactive, name and code unchanged, pointing at the survivor, readable.
        call(get("/api/v1/suppliers/" + dup), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alpha Distributors (old)"))
                .andExpect(jsonPath("$.code").value("SD1"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.mergedIntoId").value(keep.toString()))
                .andExpect(jsonPath("$.mergedIntoName").value("Alpha Distributors"))
                .andExpect(jsonPath("$.version").value(1));
        call(get("/api/v1/suppliers/" + keep), owner).andExpect(jsonPath("$.mergedIntoId").doesNotExist())
                .andExpect(jsonPath("$.name").value("Alpha Distributors"));

        // Can't be changed, reactivated or used again; the lookups say so.
        call(put("/api/v1/parties/" + dup + "/opening-balance").header("If-Match", "\"1\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"10\",\"side\":\"DR\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_MERGED"));
        call(put("/api/v1/suppliers/" + dup + "/prices/" + itemA).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"agreedRate\":\"15.0000\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_MERGED"));
        runAs(owner, () -> {
            SupplierLookup.SupplierRef ref = supplierLookup.find(owner.tenantId(), dup).orElseThrow();
            assertThat(ref.active()).isFalse();
            assertThat(ref.merged()).isTrue();
            assertThat(supplierLookup.find(owner.tenantId(), keep).orElseThrow().merged()).isFalse();
        });

        // Audit: one MERGE entry on each party, counts only.
        Map<String, Object> merged = auditOf(owner, "SUPPLIER", dup);
        assertThat(merged.get("summary").toString()).contains("supplier SD1 into supplier SK1")
                .doesNotContain("Alpha");
        assertThat((String) merged.get("before")).contains("\"active\": true");
        assertThat((String) merged.get("after")).contains("\"active\": false").contains(keep.toString())
                .contains("purchase_invoice");
        Map<String, Object> survivor = auditOf(owner, "SUPPLIER", keep);
        assertThat((String) survivor.get("after")).contains(dup.toString());

        // Final: nothing can be merged again, either way round; a merged one is not offered in the pickers.
        merge(owner, keep, dup, 1, 1, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_ALREADY_MERGED"));
        merge(owner, dup, keep, 1, 1, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_ALREADY_MERGED"));
        call(get(BASE + "/candidates?kind=SUPPLIER"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(keep.toString()));
    }

    @Test
    void invoiceNumberClashStopsTheMergeAndChangesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmclash", "items-terms");
        Books books = books(owner);
        UUID keep = party(owner, "SUPPLIER", null, "Keep Pharma", null);
        UUID dup = party(owner, "SUPPLIER", null, "Dup Pharma", null);
        UUID item = item(owner, "Cetirizine");
        invoice(owner, books, keep, "PI/1", "INV-77", "100.0000", "5.0000", "105.0000", item);
        invoice(owner, books, dup, "PI/2", " inv-77 ", "200.0000", "10.0000", "210.0000", item);
        document(owner, "purchase_order", books, dup, "PO/1");

        merge(owner, keep, dup, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_DOCUMENT_CLASH"));
        // All or nothing: the party is still active and unmerged, and the order was not moved either.
        assertThat(count(owner, "select count(*) from party where merged_into_id is not null")).isZero();
        assertThat(count(owner, "select count(*) from purchase_order where party_id = '" + dup + "'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from purchase_invoice where party_id = '" + dup + "'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where action = 'MERGE'")).isZero();
        call(get("/api/v1/suppliers/" + dup), owner).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0));
    }

    // ---------------------------------------------------------------- customers

    @Test
    void customerMergeMovesSalesRecordsAndKeepsSnapshots() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmcus", "items-terms");
        Books books = books(owner);
        UUID keep = party(owner, "CUSTOMER", "CK1", "Ramesh Kumar", null);
        UUID dup = party(owner, "CUSTOMER", "CD1", "Ramesh Kumar.", null);
        UUID inv1 = salesInvoice(owner, books, keep, "Ramesh Kumar", "INV/1", "590.0000", "500.0000", "90.0000", "590.0000");
        UUID inv2 = salesInvoice(owner, books, dup, "Ramesh K", "INV/2", "1180.5000", "1000.0000", "180.5000", "1180.5000");
        heldBill(owner, books, dup);
        salesReturn(owner, books, dup, "SR/1");
        creditNote(owner, books, dup, "CN/1");
        sales_setup(owner, keep);
        sales_setup(owner, dup);
        BigDecimal before = salesTotal(owner, keep).add(salesTotal(owner, dup));
        assertThat(before).isEqualByComparingTo("1770.5000");

        merge(owner, keep, dup, 0, 0, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("CUSTOMER"))
                .andExpect(jsonPath("$.moved[?(@.key=='sales_invoice')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='held_bill')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='sales_return')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='sales_credit_note')].count").value(1))
                .andExpect(jsonPath("$.moved[?(@.key=='customer_sales_setup')]").isEmpty());

        for (String table : List.of("sales_invoice", "held_bill", "sales_return", "sales_credit_note")) {
            assertThat(count(owner, "select count(*) from " + table + " where party_id = '" + dup + "'")).as(table).isZero();
        }
        // The survivor already had a route / salesman setup, so the duplicate's stays on it.
        assertThat(count(owner, "select count(*) from customer_sales_setup where party_id = '" + dup + "'")).isEqualTo(1);
        assertThat(salesTotal(owner, keep)).isEqualByComparingTo(before);
        assertThat(salesTotal(owner, dup)).isEqualByComparingTo("0");
        // The posted invoice keeps what it said when it was issued.
        Map<String, Object> row = TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.queryForMap("select customer_name, customer_gstin, doc_no, grand_total, status from sales_invoice where id = ?", inv2));
        assertThat(row.get("customer_name")).isEqualTo("Ramesh K");
        assertThat(row.get("doc_no")).isEqualTo("INV/2");
        assertThat((BigDecimal) row.get("grand_total")).isEqualByComparingTo("1180.5000");
        assertThat(row.get("status")).isEqualTo("POSTED");
        assertThat(count(owner, "select count(*) from sales_invoice where id = '" + inv1 + "' and party_id = '" + keep + "'")).isEqualTo(1);

        call(get("/api/v1/customers/" + dup), owner).andExpect(jsonPath("$.mergedIntoId").value(keep.toString()))
                .andExpect(jsonPath("$.mergedIntoName").value("Ramesh Kumar")).andExpect(jsonPath("$.active").value(false));
        runAs(owner,                 () -> assertThat(customerLookup.find(owner.tenantId(), dup).orElseThrow().merged()).isTrue());

        // A customer whose setup the survivor lacks: the setup moves.
        UUID keep2 = party(owner, "RETAILER", null, "Retail Hub", null);
        UUID dup2 = party(owner, "RETAILER", null, "Retail Hub 2", null);
        sales_setup(owner, dup2);
        merge(owner, keep2, dup2, 0, 0, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("RETAILER"))
                .andExpect(jsonPath("$.moved[?(@.key=='customer_sales_setup')].count").value(1));
        assertThat(count(owner, "select count(*) from customer_sales_setup where party_id = '" + keep2 + "'")).isEqualTo(1);
    }

    // ---------------------------------------------------------------- rules

    @Test
    void refusesEverythingTheRulesSay() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmrules", "items-terms");
        UUID a = party(owner, "SUPPLIER", null, "Alpha", GSTIN_A);
        UUID b = party(owner, "SUPPLIER", null, "Beta", GSTIN_B);
        UUID c = party(owner, "SUPPLIER", null, "Gamma", null);
        UUID customer = party(owner, "CUSTOMER", null, "Alpha", null);
        UUID retailer = party(owner, "RETAILER", null, "Alpha Retail", null);
        UUID doctor = party(owner, "DOCTOR", null, "Dr Test", null);
        UUID inactive = party(owner, "SUPPLIER", null, "Closed Down", null);
        runAs(owner,                 () -> jdbc.update("update party set is_active = false where id = ?", inactive));

        merge(owner, a, a, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_SAME"));
        merge(owner, a, Uuids.v7(), 0, 0, false).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_NOT_FOUND"));
        merge(owner, Uuids.v7(), a, 0, 0, false).andExpect(status().isNotFound());
        merge(owner, a, doctor, 0, 0, false).andExpect(status().isNotFound());
        merge(owner, a, customer, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_KIND_MISMATCH"));
        merge(owner, customer, retailer, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_KIND_MISMATCH"));
        merge(owner, a, inactive, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_INACTIVE"));
        merge(owner, inactive, a, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_INACTIVE"));
        // Stale version of either side.
        merge(owner, a, c, 5, 0, false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        merge(owner, a, c, 0, 5, false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        // Bad body: ids and versions are required; unknown properties are the same 400 as elsewhere.
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}"), owner).andExpect(status().isBadRequest());
        assertThat(count(owner, "select count(*) from party where merged_into_id is not null")).isZero();

        // Different GSTINs: refused until the owner says they are the same business.
        call(get(BASE + "/preview?keepId=" + a + "&mergeId=" + b), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.gstinDiffers").value(true))
                .andExpect(jsonPath("$.fields[?(@.key=='gstin')].differs").value(true));
        merge(owner, a, b, 0, 0, false).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_GSTIN_MISMATCH"));
        assertThat(count(owner, "select count(*) from party where merged_into_id is not null")).isZero();
        merge(owner, a, b, 0, 0, true).andExpect(status().isOk());
        // The survivor keeps its own GSTIN and nothing is copied from the duplicate; the duplicate is unchanged.
        Map<String, Object> keep = partyRow(owner, a);
        Map<String, Object> dup = partyRow(owner, b);
        assertThat(keep.get("gstin")).isEqualTo(GSTIN_A);
        assertThat(keep.get("name")).isEqualTo("Alpha");
        assertThat(dup.get("gstin")).isEqualTo(GSTIN_B);
        assertThat(dup.get("name")).isEqualTo("Beta");
        assertThat(dup.get("is_active")).isEqualTo(false);

        // One side without a GSTIN is not a difference; the preview flags none.
        call(get(BASE + "/preview?keepId=" + a + "&mergeId=" + c), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.gstinDiffers").value(false));
        // Preview refuses what the merge would.
        call(get(BASE + "/preview?keepId=" + a + "&mergeId=" + b), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_ALREADY_MERGED"));
        call(get(BASE + "/preview?keepId=" + a + "&mergeId=" + a), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_SAME"));
        call(get(BASE + "/preview?keepId=" + a + "&mergeId=" + customer), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_KIND_MISMATCH"));
        call(get(BASE + "/preview?keepId=" + a + "&mergeId=" + Uuids.v7()), owner).andExpect(status().isNotFound());
    }

    @Test
    void candidatesListOneKindWithSearchAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmcand", "items-terms");
        party(owner, "SUPPLIER", "S1", "Alpha Distributors", GSTIN_A);
        party(owner, "SUPPLIER", "S2", "Beta Pharma", null);
        party(owner, "CUSTOMER", "C1", "Alpha Customer", null);
        party(owner, "RETAILER", "R1", "Alpha Retailer", null);
        party(owner, "DOCTOR", "D1", "Dr Alpha", null);
        call(get(BASE + "/candidates?kind=supplier"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.items[0].gstin").value(GSTIN_A))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].version").value(0));
        call(get(BASE + "/candidates?kind=CUSTOMER&q=alpha"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].code").value("C1"));
        call(get(BASE + "/candidates?kind=RETAILER"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/candidates?kind=SUPPLIER&size=1&page=1"), owner)
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + "/candidates?kind=DOCTOR"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_MERGE_KIND_INVALID"));
        call(get(BASE + "/candidates"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/candidates?kind=SUPPLIER&q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_SEARCH_TOO_SHORT"));
        call(get(BASE + "/candidates?kind=SUPPLIER&size=0"), owner).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- tenants and permissions

    @Test
    void anotherTenantsPartiesAreInvisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pmtena", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pmtenb", "items-terms");
        UUID a1 = party(a, "SUPPLIER", null, "A One", null);
        UUID a2 = party(a, "SUPPLIER", null, "A Two", null);
        UUID b1 = party(b, "SUPPLIER", null, "B One", null);
        UUID b2 = party(b, "SUPPLIER", null, "B Two", null);

        merge(b, a1, a2, 0, 0, false).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PARTY_NOT_FOUND"));
        merge(b, b1, a2, 0, 0, false).andExpect(status().isNotFound());
        merge(b, a1, b2, 0, 0, false).andExpect(status().isNotFound());
        call(get(BASE + "/preview?keepId=" + a1 + "&mergeId=" + a2), b).andExpect(status().isNotFound());
        call(get(BASE + "/preview?keepId=" + b1 + "&mergeId=" + a2), b).andExpect(status().isNotFound());
        call(get(BASE + "/candidates?kind=SUPPLIER"), b).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[?(@.name=='A One')]").isEmpty());
        assertThat(count(a, "select count(*) from party where merged_into_id is not null")).isZero();
        call(get("/api/v1/suppliers/" + a1), a).andExpect(jsonPath("$.version").value(0));

        merge(a, a1, a2, 0, 0, false).andExpect(status().isOk());
        merge(b, b1, b2, 0, 0, false).andExpect(status().isOk());
        call(get("/api/v1/suppliers/" + a2), b).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheOwnerMerges() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmperm", "items-terms");
        UUID k = party(owner, "SUPPLIER", null, "Keep", null);
        UUID d = party(owner, "SUPPLIER", null, "Dup", null);
        for (String role : List.of("BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT")) {
            String bearer = staffBearer(owner, role);
            mvc.perform(post(BASE).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(body(k, d, 0, 0, false))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/preview?keepId=" + k + "&mergeId=" + d).header("Authorization", bearer))
                    .andExpect(status().isForbidden());
            mvc.perform(get(BASE + "/candidates?kind=SUPPLIER").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }
        assertThat(count(owner, "select count(*) from party where merged_into_id is not null")).isZero();
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body(k, d, 0, 0, false)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/candidates?kind=SUPPLIER")).andExpect(status().isUnauthorized());
        merge(owner, k, d, 0, 0, false).andExpect(status().isOk());
    }

    @Test
    void oppositeMergesOfTheSamePairDoNotDeadlock() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pmrace", "items-terms");
        UUID p1 = party(owner, "SUPPLIER", null, "Race One", null);
        UUID p2 = party(owner, "SUPPLIER", null, "Race Two", null);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Integer> first = pool.submit(() -> {
                go.await();
                return merge(owner, p1, p2, 0, 0, false).andReturn().getResponse().getStatus();
            });
            Future<Integer> second = pool.submit(() -> {
                go.await();
                return merge(owner, p2, p1, 0, 0, false).andReturn().getResponse().getStatus();
            });
            go.countDown();
            int s1 = first.get(60, TimeUnit.SECONDS);
            int s2 = second.get(60, TimeUnit.SECONDS);
            // Exactly one wins; the other is refused (already merged, or its versions are stale), never a 500.
            assertThat(List.of(s1, s2)).containsOnlyOnce(200);
            assertThat(s1 == 200 ? s2 : s1).isIn(409, 422);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count(owner, "select count(*) from party where merged_into_id is not null")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where action = 'MERGE'")).isEqualTo(2);
    }

    @Test
    void databaseConstraints() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pmdb", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pmdbb", "items-terms");
        UUID one = party(a, "SUPPLIER", null, "One", null);
        UUID two = party(a, "SUPPLIER", null, "Two", null);
        UUID other = party(b, "SUPPLIER", null, "Other tenant", null);

        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = id, merged_at = now() where id = ?", one)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_party_merged_not_self");
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ?, merged_at = now() where id = ?", other, two)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("fk_party_merged_into");
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update party set merged_into_id = ?, merged_at = now() where id = ?", one, two)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_party_merged_state");
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update party set is_active = false, merged_into_id = ? where id = ?", one, two)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_party_merged_state");
    }

    // ---------------------------------------------------------------- helpers

    private void runAs(SignedUp who, Runnable work) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            work.run();
            return null;
        });
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions merge(SignedUp who, UUID keep, UUID merge, long keepVersion, long mergeVersion,
            boolean confirmGstin) throws Exception {
        return call(post(BASE).contentType(MediaType.APPLICATION_JSON)
                .content(body(keep, merge, keepVersion, mergeVersion, confirmGstin)), who);
    }

    private String body(UUID keep, UUID merge, long keepVersion, long mergeVersion, boolean confirm) {
        return "{\"keepId\":\"%s\",\"mergeId\":\"%s\",\"keepVersion\":%d,\"mergeVersion\":%d,\"confirmGstinDiffers\":%s}"
                .formatted(keep, merge, keepVersion, mergeVersion, confirm);
    }

    private Map<String, Object> auditOf(SignedUp who, String entity, UUID id) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForMap("""
                select action, summary, before::text as before, after::text as after from audit_log
                 where entity_type = ? and action = 'MERGE' and entity_id = ?""", entity, id.toString()));
    }

    private Map<String, Object> partyRow(SignedUp who, UUID id) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.queryForMap("select name, gstin, is_active from party where id = ?", id));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private BigDecimal postedTotal(SignedUp who, UUID supplier) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select coalesce(sum(grand_total), 0) from purchase_invoice where party_id = ? and status = 'POSTED'",
                BigDecimal.class, supplier));
    }

    private BigDecimal salesTotal(SignedUp who, UUID customer) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select coalesce(sum(grand_total), 0) from sales_invoice where party_id = ? and status = 'POSTED'",
                BigDecimal.class, customer));
    }

    private BigDecimal rateOf(SignedUp who, UUID supplier, UUID item) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select agreed_rate from supplier_item_rate where party_id = ? and item_id = ?", BigDecimal.class,
                supplier, item));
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

    private UUID party(SignedUp who, String type, String code, String name, String gstin) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, code, name, gstin, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, code, name, gstin, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, who.tenantId(), name));
        return id;
    }

    /** A posted purchase invoice with one line. */
    private void invoice(SignedUp who, Books books, UUID supplier, String docNo, String supplierNo, String taxable,
            String tax, String grand, UUID item) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                        supplier_invoice_no, supplier_invoice_date, status, taxable_total, cgst_total, sgst_total,
                        grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, date '2026-05-01', ?, ?, date '2026-05-01', 'POSTED', ?::numeric,
                        ?::numeric / 2, ?::numeric / 2, ?::numeric, now(), now(), now())""",
                    id, who.tenantId(), books.branch(), books.fy(), docNo, supplier, supplierNo, taxable, tax, tax,
                    grand);
            jdbc.update("""
                    insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, qty, rate, taxable,
                        gst_rate, cgst, sgst, line_total, created_at, updated_at)
                    values (?, ?, ?, 1, ?, 10, 100, ?::numeric, 5, ?::numeric / 2, ?::numeric / 2, ?::numeric,
                        now(), now())""", Uuids.v7(), who.tenantId(), id, item, taxable, tax, tax, grand);
            return null;
        });
    }

    /** A draft purchase order or goods receipt (same minimal columns). */
    private UUID document(SignedUp who, String table, Books books, UUID supplier, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into " + table + """
                 (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, created_at, updated_at)
                values (?, ?, ?, ?, ?, date '2026-05-02', ?, now(), now())""",
                id, who.tenantId(), books.branch(), books.fy(), docNo, supplier));
        return id;
    }

    private void rate(SignedUp who, UUID supplier, UUID item, String rate) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into supplier_item_rate (id, tenant_id, party_id, item_id, agreed_rate, created_at, updated_at)
                values (?, ?, ?, ?, ?::numeric, now(), now())""", Uuids.v7(), who.tenantId(), supplier, item, rate));
    }

    private void preferred(SignedUp who, UUID item, int rank, UUID supplier) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item_preferred_supplier (tenant_id, item_id, rank, party_id, created_at, updated_at)
                values (?, ?, ?, ?, now(), now())""", who.tenantId(), item, rank, supplier));
    }

    private UUID purchaseReturn(SignedUp who, Books books, UUID supplier, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_return (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, reason,
                                             created_at, updated_at)
                values (?, ?, ?, ?, ?, date '2026-05-03', ?, 'EXPIRED', now(), now())""",
                id, who.tenantId(), books.branch(), books.fy(), docNo, supplier));
        return id;
    }

    private void debitNote(SignedUp who, Books books, UUID supplier, UUID returnId, String docNo) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                                                 return_id, created_at, updated_at)
                values (?, ?, ?, ?, ?, date '2026-05-03', ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), docNo, supplier, returnId));
    }

    private void claim(SignedUp who, Books books, UUID supplier, String docNo) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into supplier_claim (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, claim_type,
                                            created_at, updated_at)
                values (?, ?, ?, ?, ?, date '2026-05-04', ?, 'EXPIRY', now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), docNo, supplier));
    }

    private void licence(SignedUp who, UUID party, String number) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party_licence (id, tenant_id, party_id, kind, number, valid_to, created_at, updated_at)
                values (?, ?, ?, 'FSSAI', ?, date '2030-01-01', now(), now())""",
                Uuids.v7(), who.tenantId(), party, number));
    }

    private UUID salesInvoice(SignedUp who, Books books, UUID party, String customerName, String docNo, String gross,
            String taxable, String tax, String net) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, customer_gstin, status, gross_total, discount_total, taxable_total, cgst_total,
                    sgst_total, round_off, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, date '2026-05-05', ?, ?, null, 'POSTED', ?::numeric, ?::numeric - ?::numeric,
                    ?::numeric, ?::numeric / 2, ?::numeric / 2, 0, ?::numeric, now(), now(), now())""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, party, customerName, gross,
                gross, taxable, taxable, tax, tax, net));
        return id;
    }

    private void heldBill(SignedUp who, Books books, UUID party) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into held_bill (id, tenant_id, branch_id, held_by, held_at, party_id, created_at, updated_at)
                values (?, ?, ?, ?, now(), ?, now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), who.userId(), party));
    }

    private void salesReturn(SignedUp who, Books books, UUID party, String no) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, party_id,
                                          reason_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, date '2026-05-06', ?,
                        (select code from lookup_option where list_code = 'sales_return_reason' order by sort_order limit 1),
                        now(), now())""", Uuids.v7(), who.tenantId(), books.branch(), books.fy(), no, party));
    }

    private void creditNote(SignedUp who, Books books, UUID party, String no) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                                               created_at, updated_at)
                values (?, ?, ?, ?, ?, date '2026-05-06', ?, now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), no, party));
    }

    private void sales_setup(SignedUp who, UUID party) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into customer_sales_setup (tenant_id, party_id, rate_level, created_at, updated_at)
                values (?, ?, 'A', now(), now())""", who.tenantId(), party));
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
