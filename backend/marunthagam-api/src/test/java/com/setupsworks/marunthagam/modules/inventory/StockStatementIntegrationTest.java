package com.setupsworks.marunthagam.modules.inventory;

import static com.setupsworks.marunthagam.modules.inventory.LedgerFixture.at;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.YearMonth;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stock and sales statement per company (WHS-17) on PostgreSQL 17: the ledger replayed for a month (opening, purchase,
 * purchase return, sales without the free units, sales return, free, other movements, closing), grouping by company,
 * filters, the CSV download, the email to the company, permissions and another business. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockStatementIntegrationTest {

    private static final String URL = "/api/v1/stock-statements";
    private static final YearMonth MONTH = YearMonth.from(LedgerFixture.TODAY).minusMonths(1);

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

    private record World(Branches br, UUID acme, UUID zed, UUID itemA, UUID itemB, UUID itemC, UUID itemD) {
    }

    private UUID company(SignedUp who, String name, String email) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, is_active, email, created_at, updated_at)
                values (?, ?, ?, true, ?, now(), now())""", id, who.tenantId(), name, email));
        return id;
    }

    private void link(SignedUp who, UUID item, UUID company) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update item set manufacturer_id = ? where id = ?", company, item));
    }

    private void typed(SignedUp who, UUID branch, UUID batch, String qty, Instant when, String type) {
        fx().movement(who, branch, batch, qty, when, type, null, null);
    }

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    /** A sale of 25 + 5 free of one batch on day 10 of the month: one sales line, one SALE movement of -30. */
    private void saleWithFree(SignedUp who, Branches br, UUID item, UUID batch) {
        UUID company = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, br.main()));
        UUID fy = Uuids.v7();
        UUID invoice = Uuids.v7();
        UUID line = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", fy, who.tenantId(), company, Date.valueOf(MONTH.minusMonths(2).atDay(1)),
                    Date.valueOf(MONTH.plusMonths(6).atDay(1)), Date.valueOf(MONTH.minusMonths(2).atDay(1)));
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type, customer_name,
                        payment_mode_label, status, grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, 'INV-S1', ?, 'WHOLESALE', 'Ravi Stores', 'CREDIT', 'POSTED', 100, ?, ?, ?)""",
                    invoice, who.tenantId(), br.main(), company, fy, Date.valueOf(MONTH.atDay(10)), now, now, now);
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_id, qty, free_qty, rate,
                        gst_rate, taxable, line_total, created_at, updated_at)
                    values (?, ?, ?, ?, 1, ?, 'Aceclo 100', ?, 25, 5, 4, 12, 100, 112, now(), now())""", line, who.tenantId(), br.main(), invoice, item, batch);
            jdbc.update("""
                    insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, source_type, source_id,
                        source_line_id, occurred_at, created_at)
                    values (?, ?, ?, ?, -30, 'SALE', 'SALES_INVOICE', ?, ?, ?, now())""", Uuids.v7(), who.tenantId(), br.main(), batch, invoice, line,
                    OffsetDateTime.ofInstant(at(MONTH.atDay(10), 11, 0, 0), ZoneOffset.UTC));
            return null;
        });
    }

    /**
     * Acme Pharma (has an email): A (batch on Main: opening 100, purchase 50, sale 25 + 5 free, return 2, purchase return 4,
     * adjustment -1, and a sale AFTER the month that must not count), B (20 in stock since before the month, nothing in it).
     * Zed Labs (no email): D on the second shop, purchase 7. No company: C, purchase 10. E nets to zero before the month and
     * has no movement in it, so it is not listed.
     */
    private World ledger(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID acme = company(who, "Acme Pharma", "orders@acme.example");
        UUID zed = company(who, "Zed Labs", null);
        UUID a = fx.item(who, "Aceclo 100", "ACE100");
        UUID b = fx.item(who, "Bromhex Syrup", "BRO200");
        UUID c = fx.item(who, "Calcium 500", "CAL500");
        UUID d = fx.item(who, "Dolo 650", "DOL650");
        UUID e = fx.item(who, "Eno Sachet", "ENO100");
        link(who, a, acme);
        link(who, b, acme);
        link(who, d, zed);
        UUID a1 = fx.batch(who, br.main(), a, "A1", "2", null);
        UUID b1 = fx.batch(who, br.main(), b, "B1", "2", null);
        UUID c1 = fx.batch(who, br.main(), c, "C1", "2", null);
        UUID d1 = fx.batch(who, br.second(), d, "D1", "2", null);
        UUID e1 = fx.batch(who, br.main(), e, "E1", "2", null);
        Instant before = at(MONTH.minusMonths(1).atDay(20), 11, 0, 0);
        typed(who, br.main(), a1, "100", before, "OPENING");
        typed(who, br.main(), b1, "20", before, "OPENING");
        typed(who, br.main(), e1, "5", before, "OPENING");
        typed(who, br.main(), e1, "-5", before.plusSeconds(60), "ADJUSTMENT");
        typed(who, br.main(), a1, "50", at(MONTH.atDay(3), 11, 0, 0), "PURCHASE");
        typed(who, br.main(), a1, "2", at(MONTH.atDay(12), 11, 0, 0), "SALES_RETURN");
        typed(who, br.main(), a1, "-4", at(MONTH.atDay(15), 11, 0, 0), "PURCHASE_RETURN");
        typed(who, br.main(), a1, "-1", at(MONTH.atDay(20), 11, 0, 0), "ADJUSTMENT");
        typed(who, br.main(), a1, "-10", Instant.now(), "SALE");
        typed(who, br.main(), c1, "10", at(MONTH.atDay(5), 11, 0, 0), "PURCHASE");
        typed(who, br.second(), d1, "7", at(MONTH.atDay(5), 11, 0, 0), "PURCHASE");
        saleWithFree(who, br, a, a1);
        return new World(br, acme, zed, a, b, c, d);
    }

    /** The statement emails sent so far (sign-up sends its own confirmation mail through the same sender). */
    private java.util.List<OutgoingEmail> statementEmails(ArgumentCaptor<OutgoingEmail> captor) {
        verify(emailSender, atLeast(0)).send(captor.capture());
        return captor.getAllValues().stream().filter(m -> m.subject().startsWith("Stock and sales statement")).toList();
    }

    private ResultActions read(String bearer, String query) throws Exception {
        return mvc.perform(get(URL + "?month=" + MONTH + query).header("Authorization", bearer));
    }

    @Test
    void replaysTheLedgerForAMonthPerCompany() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stmt-a", "items-terms");
        World w = ledger(owner);
        String bearer = owner.bearer();

        read(bearer, "").andExpect(status().isOk()).andExpect(jsonPath("$.month").value(MONTH.toString()))
                .andExpect(jsonPath("$.from").value(MONTH.atDay(1).toString())).andExpect(jsonPath("$.inProgress").value(false))
                .andExpect(jsonPath("$.totalItems").value(4))
                // Company by company (those without one last), medicines by name.
                .andExpect(jsonPath("$.items[0].itemName").value("Aceclo 100")).andExpect(jsonPath("$.items[0].manufacturerName").value("Acme Pharma"))
                .andExpect(jsonPath("$.items[0].opening").value("100.0000")).andExpect(jsonPath("$.items[0].purchase").value("50.0000"))
                .andExpect(jsonPath("$.items[0].purchaseReturn").value("4.0000")).andExpect(jsonPath("$.items[0].sales").value("25.0000"))
                .andExpect(jsonPath("$.items[0].free").value("5.0000")).andExpect(jsonPath("$.items[0].salesReturn").value("2.0000"))
                .andExpect(jsonPath("$.items[0].other").value("-1.0000")).andExpect(jsonPath("$.items[0].closing").value("117.0000"))
                .andExpect(jsonPath("$.items[1].itemName").value("Bromhex Syrup")).andExpect(jsonPath("$.items[1].opening").value("20.0000"))
                .andExpect(jsonPath("$.items[1].closing").value("20.0000")).andExpect(jsonPath("$.items[1].purchase").value("0.0000"))
                .andExpect(jsonPath("$.items[2].manufacturerName").value("Zed Labs")).andExpect(jsonPath("$.items[2].purchase").value("7.0000"))
                .andExpect(jsonPath("$.items[3].itemName").value("Calcium 500")).andExpect(jsonPath("$.items[3].manufacturerName").doesNotExist())
                .andExpect(jsonPath("$.totals.itemCount").value(4)).andExpect(jsonPath("$.totals.opening").value("120.0000"))
                .andExpect(jsonPath("$.totals.purchase").value("67.0000")).andExpect(jsonPath("$.totals.sales").value("25.0000"))
                .andExpect(jsonPath("$.totals.free").value("5.0000")).andExpect(jsonPath("$.totals.closing").value("154.0000"));

        // Filters: one company, one branch, a search, paging.
        read(bearer, "&manufacturerId=" + w.acme()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.totals.closing").value("137.0000"));
        read(bearer, "&branchId=" + w.br().second()).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Dolo 650"))
                .andExpect(jsonPath("$.items[0].opening").value("0.0000"));
        read(bearer, "&q=brom").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Bromhex Syrup"));
        read(bearer, "&q=%25").andExpect(jsonPath("$.totalItems").value(0));
        read(bearer, "&size=2&page=1").andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Dolo 650"));
        read(bearer, "&size=2&page=5").andExpect(jsonPath("$.items").isEmpty());
        // The month after has the closing stock as its opening, and the sale made "now" in its movements.
        mvc.perform(get(URL + "?month=" + MONTH.plusMonths(1)).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.itemName == 'Aceclo 100')].opening").value("117.0000"))
                .andExpect(jsonPath("$.items[?(@.itemName == 'Aceclo 100')].sales").value("10.0000"));
        // Bad input.
        mvc.perform(get(URL + "?month=" + YearMonth.now().plusMonths(1)).header("Authorization", bearer)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_STATEMENT_MONTH_INVALID"));
        read(bearer, "&q=b").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        read(bearer, "&branchId=" + UUID.randomUUID()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        read(bearer, "&manufacturerId=" + UUID.randomUUID()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INVENTORY_STATEMENT_COMPANY_NOT_FOUND"));
        read(bearer, "&size=201").andExpect(status().isBadRequest());
    }

    @Test
    void theFileHasEveryRowAndTheCompanyCanBeEmailedOnlyAtItsOwnAddress() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stmt-b", "items-terms");
        World w = ledger(owner);
        String csv = mvc.perform(get(URL + "?month=" + MONTH + "&manufacturerId=" + w.acme()).header("Authorization", owner.bearer())
                .accept("text/csv")).andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("Company,Medicine code,Medicine,Opening,Purchase,Purchase return,Sales,Sales return,Free,Other movements,Closing")
                .contains("Acme Pharma,ACE100,Aceclo 100,100.0000,50.0000,4.0000,25.0000,2.0000,5.0000,-1.0000,117.0000").doesNotContain("Zed Labs");

        // Email: the address is the company's own; none from the request.
        when(emailSender.enabled()).thenReturn(true);
        String body = "{\"month\":\"%s\",\"manufacturerId\":\"%s\"}";
        mvc.perform(post(URL + "/email").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(body.formatted(MONTH, w.acme())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.companyName").value("Acme Pharma")).andExpect(jsonPath("$.items").value(2));
        ArgumentCaptor<OutgoingEmail> sent = ArgumentCaptor.forClass(OutgoingEmail.class);
        var statements = statementEmails(sent);
        assertThat(statements).hasSize(1);
        assertThat(statements.get(0).to()).isEqualTo("orders@acme.example");
        assertThat(statements.get(0).attachments()).hasSize(1);
        assertThat(new String(statements.get(0).attachments().get(0).data())).contains("Aceclo 100").doesNotContain("Calcium");
        mvc.perform(post(URL + "/email").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(body.formatted(MONTH, w.zed())))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_STATEMENT_NO_EMAIL"));
        when(emailSender.enabled()).thenReturn(false);
        mvc.perform(post(URL + "/email").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(body.formatted(MONTH, w.acme())))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVENTORY_STATEMENT_EMAIL_OFF"));
        mvc.perform(post(URL + "/email").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"month\":\"%s\"}".formatted(MONTH)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void permissionsAndAnotherBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "stmt-c", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "stmt-d", "items-terms");
        World w = ledger(a);
        LedgerFixture fx = fx();
        // A pharmacist can't see it; an accountant can read but not send.
        mvc.perform(get(URL + "?month=" + MONTH).header("Authorization", fx.staffBearer(a, "PHARMACIST"))).andExpect(status().isForbidden());
        String accountant = fx.staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(URL + "?month=" + MONTH).header("Authorization", accountant)).andExpect(status().isOk());
        when(emailSender.enabled()).thenReturn(true);
        mvc.perform(post(URL + "/email").header("Authorization", accountant).contentType(MediaType.APPLICATION_JSON)
                .content("{\"month\":\"%s\",\"manufacturerId\":\"%s\"}".formatted(MONTH, w.acme()))).andExpect(status().isForbidden());

        // Another business sees nothing and can't name this one's company.
        read(b.bearer(), "").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.totals.closing").value("0.0000"));
        read(b.bearer(), "&manufacturerId=" + w.acme()).andExpect(status().isNotFound());
        read(b.bearer(), "&branchId=" + w.br().main()).andExpect(status().isNotFound());
        mvc.perform(post(URL + "/email").header("Authorization", b.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"month\":\"%s\",\"manufacturerId\":\"%s\"}".formatted(MONTH, w.acme()))).andExpect(status().isNotFound());
        assertThat(statementEmails(ArgumentCaptor.forClass(OutgoingEmail.class))).isEmpty();
    }
}
