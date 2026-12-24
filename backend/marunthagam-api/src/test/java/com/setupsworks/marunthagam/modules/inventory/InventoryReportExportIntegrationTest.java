package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The inventory report downloads (Accept: text/csv on /stock, /stock/batches, /stock/expiry, /stock/low-stock and
 * /stock/valuation, RPT-16) and the near-expiry-by-supplier report (/stock/expiry/suppliers, RPT-05) on PostgreSQL 17:
 * the file and its header, that JSON stays the default, the supplier attribution rule (one supplier or none, never a
 * guess), the audit entry, the permissions of the screen and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class InventoryReportExportIntegrationTest {

    private static final String CSV = "text/csv";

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

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    /** Seven batches expiring in 10 days, each 5 on hand at cost 2, with different origins (see the test). */
    private record Stock(Branches br, UUID s1, UUID s2) {
    }

    @Test
    void suppliersAreAttributedOnlyWhenThereIsExactlyOne() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expsup", "items-terms");
        Stock st = stock(owner);

        call(get("/api/v1/stock/expiry/suppliers"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.window").value("30")).andExpect(jsonPath("$.windows[0]").value(30))
                .andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].supplierName").value("Alpha Supplies"))
                .andExpect(jsonPath("$.items[0].supplierId").value(st.s1().toString()))
                .andExpect(jsonPath("$.items[0].batches").value("2"))
                .andExpect(jsonPath("$.items[0].quantity").value("10.0000"))
                .andExpect(jsonPath("$.items[0].value").value("20.0000"))
                .andExpect(jsonPath("$.items[1].supplierName").value("Beta Pharma"))
                .andExpect(jsonPath("$.items[1].batches").value("1"))
                // Opening stock, a transfer-in-like mix, two suppliers and a purchase with no invoice: nobody's.
                .andExpect(jsonPath("$.items[2].supplierId").doesNotExist())
                .andExpect(jsonPath("$.items[2].supplierName").doesNotExist())
                .andExpect(jsonPath("$.items[2].batches").value("4"))
                .andExpect(jsonPath("$.items[2].quantity").value("20.0000"))
                .andExpect(jsonPath("$.items[2].value").value("40.0000"));

        // Same windows as the expiry dashboard: nothing is expired, so the EXPIRED view is empty; bad window is 400.
        call(get("/api/v1/stock/expiry/suppliers?window=EXPIRED"), owner).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.window").value("EXPIRED"));
        call(get("/api/v1/stock/expiry/suppliers?window=45"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_EXPIRY_WINDOW_INVALID"));
        call(get("/api/v1/stock/expiry/suppliers?branchId=" + st.br().second()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/stock/expiry/suppliers?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].supplierName").value("Beta Pharma"))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get("/api/v1/stock/expiry/suppliers?size=101"), owner).andExpect(status().isBadRequest());

        // The CSV is the whole list; an empty Supplier cell (written as "") is stock with no single supplier.
        List<String> lines = lines(csv(get("/api/v1/stock/expiry/suppliers"), owner));
        assertThat(lines).containsExactly("Supplier,Batches,Quantity,Value", "Alpha Supplies,2,10.0000,20.0000",
                "Beta Pharma,1,5.0000,10.0000", "\"\",4,20.0000,40.0000");
    }

    @Test
    void suppliersAreIsolatedPerTenantAndPermissioned() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "supa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "supb", "items-terms");
        Stock st = stock(a);

        call(get("/api/v1/stock/expiry/suppliers"), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        // Another business's branch is "not found", never leaked.
        call(get("/api/v1/stock/expiry/suppliers?branchId=" + st.br().main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        assertThat(lines(csv(get("/api/v1/stock/expiry/suppliers"), b))).hasSize(1);
        csv(get("/api/v1/stock/expiry/suppliers?branchId=" + st.br().main()), b).andExpect(status().isNotFound());

        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            mvc.perform(get("/api/v1/stock/expiry/suppliers").header("Authorization", fx().staffBearer(a, role)))
                    .andExpect(status().isOk());
        }
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = fx().staffBearer(a, role);
            mvc.perform(get("/api/v1/stock/expiry/suppliers").header("Authorization", bearer))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get("/api/v1/stock/expiry/suppliers").header("Authorization", bearer).accept(CSV))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/stock/expiry/suppliers")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyListCanBeDownloadedAndJsonStaysTheDefault() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expall", "items-terms");
        Stock st = stock(owner);
        UUID lowItem = fx().item(owner, "Low item", "LOW1");
        UUID lowBatch = fx().batch(owner, st.br().main(), lowItem, "L1", "2", null);
        fx().balance(owner, st.br().main(), lowBatch, "4");
        UUID outItem = fx().item(owner, "Out item", "OUT1");
        level(owner, st.br().main(), lowItem, "10");
        level(owner, st.br().main(), outItem, "10");

        // JSON is still the answer without a type, with */* and with application/json.
        mvc.perform(get("/api/v1/stock").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals").exists());
        mvc.perform(get("/api/v1/stock").header("Authorization", owner.bearer()).accept("*/*"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals").exists());
        mvc.perform(get("/api/v1/stock/expiry").header("Authorization", owner.bearer()).accept("application/json"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary").exists());
        // A client that prefers JSON but would take CSV still gets JSON; one that prefers CSV gets the file.
        mvc.perform(get("/api/v1/stock").header("Authorization", owner.bearer())
                .header("Accept", "application/json, text/csv;q=0.5")).andExpect(jsonPath("$.totals").exists());
        // Excel is not built: an honest 406, not a CSV pretending to be it.
        mvc.perform(get("/api/v1/stock").header("Authorization", owner.bearer())
                .accept("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(status().isNotAcceptable());

        ResultActions stock = csv(get("/api/v1/stock"), owner).andExpect(status().isOk());
        assertThat(stock.andReturn().getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"stock-\\d{8}\\.csv\"");
        List<String> stockLines = lines(stock);
        assertThat(stockLines.get(0)).isEqualTo("Medicine code,Medicine,On hand,Batches,Stock value,Earliest expiry,"
                + "Has expired batch,Has near-expiry batch");
        assertThat(stockLines).anyMatch(l -> l.startsWith("LOW1,Low item,4.0000,1,8.0000,"));
        assertThat(lines(csv(get("/api/v1/stock?q=low"), owner))).hasSize(2);
        call(get("/api/v1/stock?q=a"), owner).andExpect(status().isBadRequest());
        csv(get("/api/v1/stock?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));

        List<String> batches = lines(csv(get("/api/v1/stock/batches"), owner).andExpect(status().isOk()));
        assertThat(batches.get(0)).startsWith("Medicine code,Medicine,Branch,Batch,Manufacture date,Expiry date,MRP,");
        assertThat(batches).hasSize(9); // 7 + the low item's batch + header
        assertThat(batches).anyMatch(l -> l.contains(",L1,") && l.contains(",8.0000,ACTIVE,") && l.endsWith(",OK")
                || l.contains(",L1,") && l.contains("NEAR_EXPIRY"));

        List<String> expiry = lines(csv(get("/api/v1/stock/expiry?window=30"), owner).andExpect(status().isOk()));
        assertThat(expiry.get(0)).isEqualTo("Medicine code,Medicine,Branch,Batch,Expiry date,Days to expiry,Quantity,"
                + "MRP,Landed cost,Value,Status");
        assertThat(expiry).hasSize(8).anyMatch(l -> l.contains(",10,5.0000,20.0000,2.0000,10.0000,ACTIVE"));
        csv(get("/api/v1/stock/expiry?window=7"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_EXPIRY_WINDOW_INVALID"));

        List<String> low = lines(csv(get("/api/v1/stock/low-stock"), owner).andExpect(status().isOk()));
        assertThat(low.get(0)).isEqualTo("Medicine code,Medicine,Branch,On hand,Minimum,Maximum,Reorder quantity,"
                + "Suggested order quantity,State");
        assertThat(low).hasSize(3).anyMatch(l -> l.startsWith("LOW1,Low item,Main shop,4.0000,10.0000,,,,LOW"))
                .anyMatch(l -> l.startsWith("OUT1,Out item,Main shop,0.0000,10.0000,,,,OUT"));

        List<String> valuation = lines(csv(get("/api/v1/stock/valuation"), owner).andExpect(status().isOk()));
        assertThat(valuation).containsExactly("Branch,Quantity,Value,Batches,Batches without a cost",
                "Main shop,35.0000,70.0000,7,0"); // the ledger only: the low item's batch has a balance but no movement
        List<String> byItem = lines(csv(get("/api/v1/stock/valuation?groupBy=MEDICINE"), owner));
        assertThat(byItem.get(0)).startsWith("Medicine,");
        csv(get("/api/v1/stock/valuation?asOn=2999-01-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_AS_ON_DATE_INVALID"));

        // 7 files were written above; the refused ones left no entry.
        assertThat(exportEntries(owner)).isEqualTo(7);
    }

    @Test
    void downloadsNeedTheScreensPermissionAndStayInsideTheTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "dla", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "dlb", "items-terms");
        stock(a);

        for (String path : new String[] { "/api/v1/stock", "/api/v1/stock/batches", "/api/v1/stock/expiry",
                "/api/v1/stock/valuation" }) {
            // Cross-tenant: B downloads only a header (or the one zero row of nothing), never A's stock.
            assertThat(lines(csv(get(path), b).andExpect(status().isOk())).size()).isLessThanOrEqualTo(1);
            assertThat(lines(csv(get(path), a).andExpect(status().isOk())).size()).isGreaterThan(1);
        }
        // Low stock lists only medicines that have a reorder level: none here, for either business.
        assertThat(lines(csv(get("/api/v1/stock/low-stock"), a).andExpect(status().isOk()))).hasSize(1);
        // Stock view reads are for the stock roles; valuation is for owner / accountant / inventory manager;
        // low stock includes the pharmacist.
        String pharmacist = fx().staffBearer(a, "PHARMACIST");
        mvc.perform(get("/api/v1/stock").header("Authorization", pharmacist).accept(CSV)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/stock/low-stock").header("Authorization", pharmacist).accept(CSV))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/stock/valuation").header("Authorization", pharmacist).accept(CSV))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        String accountant = fx().staffBearer(a, "ACCOUNTANT");
        mvc.perform(get("/api/v1/stock/valuation").header("Authorization", accountant).accept(CSV))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/stock").header("Authorization", accountant).accept(CSV))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/stock").accept(CSV)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private int exportEntries(SignedUp owner) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and action = 'EXPORT' and entity_type = 'REPORT'",
                Integer.class, owner.tenantId()));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    /** Asks for the file; JSON is accepted second so an error is still a readable Problem (as the web client does). */
    private ResultActions csv(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()).header("Accept", "text/csv, application/json;q=0.9"));
    }

    /** Lines of the file after the byte-order mark. */
    private List<String> lines(ResultActions result) throws Exception {
        String csv = new String(result.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(result.andReturn().getResponse().getContentType()).startsWith("text/csv");
        assertThat(csv).startsWith("﻿");
        return List.of(csv.substring(1).split("\r\n"));
    }

    private void level(SignedUp who, UUID branch, UUID item, String min) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item_branch_setting (id, tenant_id, branch_id, item_id, min_qty, created_at, updated_at)
                values (?, ?, ?, ?, ?::numeric, now(), now())""", Uuids.v7(), who.tenantId(), branch, item, min));
    }

    /**
     * Seven batches in the main shop, all expiring in 10 days, 5 on hand at cost 2:
     * A and E bought on invoices of Alpha; D on an invoice of Beta; B bought from Alpha and also has opening stock;
     * C bought on invoices of both suppliers; F is opening stock only; G a purchase with no invoice link.
     */
    private Stock stock(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID s1 = party(who, "Alpha Supplies");
        UUID s2 = party(who, "Beta Pharma");
        UUID fy = financialYear(who, br.main());
        UUID invA = invoice(who, br.main(), fy, s1, "PI/1");
        UUID invA2 = invoice(who, br.main(), fy, s1, "PI/2");
        UUID invB = invoice(who, br.main(), fy, s2, "PI/3");
        String[] names = { "A", "B", "C", "D", "E", "F", "G" };
        for (String n : names) {
            UUID item = fx.item(who, "Item " + n, "IT-" + n);
            UUID batch = fx.batch(who, br.main(), item, "BN-" + n, "2", null);
            TenantContext.callAs(who.tenantId(), who.userId(),
                    () -> jdbc.update("update batch set expiry_date = current_date + 10 where id = ?", batch));
            fx.balance(who, br.main(), batch, "5");
            Instant t = Instant.now();
            switch (n) {
                case "A" -> fx.movement(who, br.main(), batch, "5", t, "PURCHASE", "PURCHASE_INVOICE", invA);
                case "E" -> fx.movement(who, br.main(), batch, "5", t, "PURCHASE", "PURCHASE_INVOICE", invA2);
                case "D" -> fx.movement(who, br.main(), batch, "5", t, "PURCHASE", "PURCHASE_INVOICE", invB);
                case "B" -> {
                    fx.movement(who, br.main(), batch, "3", t, "PURCHASE", "PURCHASE_INVOICE", invA);
                    fx.movement(who, br.main(), batch, "2", t, "OPENING", null, null);
                }
                case "C" -> {
                    fx.movement(who, br.main(), batch, "3", t, "PURCHASE", "PURCHASE_INVOICE", invA);
                    fx.movement(who, br.main(), batch, "2", t, "PURCHASE", "PURCHASE_INVOICE", invB);
                }
                case "F" -> fx.movement(who, br.main(), batch, "5", t, "OPENING", null, null);
                default -> fx.movement(who, br.main(), batch, "5", t, "PURCHASE", null, null);
            }
        }
        return new Stock(br, s1, s2);
    }

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

    private UUID financialYear(SignedUp who, UUID branch) {
        UUID fy = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, branch);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, current_date - 100, current_date + 200, current_date - 100, now(), now())""",
                    fy, who.tenantId(), company);
            return null;
        });
        return fy;
    }

    private UUID invoice(SignedUp who, UUID branch, UUID fy, UUID supplier, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, status, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date, ?, ?, current_date, 'POSTED', now(), now(), now())""",
                id, who.tenantId(), branch, fy, docNo, supplier, "S-" + docNo));
        return id;
    }
}
