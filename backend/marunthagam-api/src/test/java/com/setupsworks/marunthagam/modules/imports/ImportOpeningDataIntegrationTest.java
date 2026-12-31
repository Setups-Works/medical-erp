package com.setupsworks.marunthagam.modules.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The onboarding data step (AUT-10) and the two imports it offers, opening balances (PTY-10) and opening stock (INV-11),
 * on PostgreSQL 17: the dry run, row rules, approve, what lands in the stock ledger, permissions and tenant isolation.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=opening-terms"
})
@AutoConfigureMockMvc
class ImportOpeningDataIntegrationTest {

    private static final String URL = "/api/v1/imports";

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

    @Test
    void openingBalancesAreCheckedAndSetOnTheParties() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impbal", "opening-terms");
        UUID supplier = addParty(owner, "SUPPLIER", "SUP1", "Anand Pharma");
        addParty(owner, "CUSTOMER", "CUS1", "Ravi");
        UUID has = addParty(owner, "RETAILER", "RET1", "Has Balance");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set opening_balance = 5, opening_side = 'DR' where id = ?", has));

        String csv = String.join("\n", "Type,Code,Name,Amount,Dr or Cr",
                "Supplier,SUP1,,1250.5,Cr",                // 2 valid
                "customer,,ravi,300,dr",                    // 3 valid by name, any case
                "Supplier,NOPE,,10,Cr",                     // 4 unknown party
                "Customer,,Nobody,10,Dr",                   // 5 no such name
                "Retailer,RET1,,10,Dr",                     // 6 already has an opening balance
                "Customer,CUS1,,0,Dr",                      // 7 zero
                "Customer,CUS1,,12,X",                      // 8 bad side
                "Doctor,CUS1,,12,Dr",                       // 9 bad type
                "Supplier,SUP1,,99,Dr");                    // 10 same party twice in the file
        UUID job = upload(owner, "opening_balances", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(2))
                .andExpect(jsonPath("$.errorRows").value(7));
        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse()
                .getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 4)].errors[*].code"))
                .containsExactly("PARTY_OPENING_PARTY_UNKNOWN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 5)].errors[*].code"))
                .containsExactly("PARTY_OPENING_PARTY_UNKNOWN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 6)].errors[*].code"))
                .containsExactly("PARTY_OPENING_EXISTS");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 7)].errors[*].code"))
                .containsExactly("PARTY_OPENING_AMOUNT_INVALID");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 8)].errors[*].code"))
                .containsExactly("PARTY_OPENING_SIDE_REQUIRED");

        String etag = call(get(URL + "/" + job), owner).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), owner).andExpect(status().isAccepted());
        awaitStatus(owner, job, "COMPLETED");
        assertThat(stored(owner, "select opening_balance || ' ' || opening_side from party where code = 'SUP1'"))
                .isEqualTo("1250.5000 CR");
        assertThat(stored(owner, "select opening_balance || ' ' || opening_side from party where code = 'CUS1'"))
                .isEqualTo("300.0000 DR");
        call(get("/api/v1/parties/" + supplier + "/terms"), owner).andExpect(jsonPath("$.openingBalance").value("1250.50"));
        assertThat(count(owner, "select count(*) from audit_log where action = 'UPDATE' and summary like 'Set the opening balance%'"))
                .isEqualTo(2);
    }

    @Test
    void outstandingBillsAreCheckedStoredAndAddedUpIntoTheOpeningBalance() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impbill", "opening-terms");
        switchOn(owner);
        addParty(owner, "SUPPLIER", "SUP1", "Anand Pharma");
        addParty(owner, "CUSTOMER", "CUS1", "Ravi");
        UUID hand = addParty(owner, "CUSTOMER", "CUS2", "Hand Set");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update party set opening_balance = 5, opening_side = 'DR' where id = ?", hand));

        String csv = String.join("\n", "Type,Code,Name,Bill number,Bill date,Due date,Amount",
                "Supplier,SUP1,,B-1,2026-03-15,2026-04-14,1000.50",   // 2 valid
                "supplier,,anand pharma,B-2,20/03/2026,,250",          // 3 valid: by name, Indian date, due = bill date
                "Customer,CUS1,,C-1,2026-03-01,2026-03-31,300",        // 4 valid
                "Supplier,SUP1,,b-1,2026-03-16,,10",                   // 5 same bill number again in the file
                "Customer,CUS2,,C-9,2026-03-01,,10",                   // 6 balance not made of bills
                "Customer,CUS1,,C-2,2999-01-01,,10",                   // 7 future date
                "Customer,CUS1,,C-3,2026-03-10,2026-03-01,10",         // 8 due before bill
                "Customer,CUS1,,C-4,31/02/2026,,10",                   // 9 not a date
                "Customer,CUS1,,C-5,2026-03-10,,0",                    // 10 zero
                "Customer,NOPE,,C-6,2026-03-10,,10");                  // 11 unknown party
        UUID job = upload(owner, "opening_bills", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(3))
                .andExpect(jsonPath("$.errorRows").value(7));
        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse()
                .getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 6)].errors[*].code"))
                .containsExactly("PARTY_OPENING_EXISTS_NO_BILLS");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 7)].errors[*].code"))
                .containsExactly("PARTY_OPENING_BILL_DATE_FUTURE");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 8)].errors[*].code"))
                .containsExactly("PARTY_OPENING_DUE_BEFORE_BILL");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 9)].errors[*].code"))
                .containsExactly("PARTY_OPENING_BILL_DATE_INVALID");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 10)].errors[*].code"))
                .containsExactly("PARTY_OPENING_AMOUNT_INVALID");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 11)].errors[*].code"))
                .containsExactly("PARTY_OPENING_PARTY_UNKNOWN");
        assertThat(count(owner, "select count(*) from party_opening_bill")).isZero();

        String etag = call(get(URL + "/" + job), owner).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), owner).andExpect(status().isAccepted());
        awaitStatus(owner, job, "COMPLETED");
        assertThat(count(owner, "select count(*) from party_opening_bill")).isEqualTo(3);
        assertThat(stored(owner, "select opening_balance || ' ' || opening_side from party where code = 'SUP1'"))
                .isEqualTo("1250.5000 CR");
        assertThat(stored(owner, "select opening_balance || ' ' || opening_side from party where code = 'CUS1'"))
                .isEqualTo("300.0000 DR");
        assertThat(stored(owner, "select due_date::text from party_opening_bill where bill_no = 'B-2'"))
                .isEqualTo("2026-03-20");
        assertThat(count(owner, "select count(*) from audit_log where summary like 'Added an outstanding bill%'"))
                .isEqualTo(3);

        // A second file adds to the same balance; repeating a bill number or a hand-typed balance is refused.
        UUID again = upload(owner, "opening_bills", "Type,Code,Bill number,Bill date,Amount\n"
                + "Supplier,SUP1,B-3,2026-03-20,100\nSupplier,SUP1,B-1,2026-03-20,100\n");
        awaitStatus(owner, again, "VALIDATED");
        call(get(URL + "/" + again), owner).andExpect(jsonPath("$.validRows").value(1))
                .andExpect(jsonPath("$.errorRows").value(1));
        // The opening-balances import no longer overwrites a balance made of bills.
        UUID bal = upload(owner, "opening_balances", "Type,Code,Amount,Dr or Cr\nSupplier,SUP1,5,Cr\n");
        awaitStatus(owner, bal, "VALIDATED");
        call(get(URL + "/" + bal), owner).andExpect(jsonPath("$.validRows").value(0));

        // The outstanding views age the bills by their own dates and do not count the opening balance twice.
        UUID supplier = UUID.fromString(stored(owner, "select id::text from party where code = 'SUP1'"));
        call(get("/api/v1/suppliers/" + supplier + "/outstanding"), owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(2))
                .andExpect(jsonPath("$.bills[0].docNo").value("B-2"))
                .andExpect(jsonPath("$.bills[0].dueDate").value("2026-03-20"))
                .andExpect(jsonPath("$.bills[1].docNo").value("B-1"))
                .andExpect(jsonPath("$.bills[1].dueDate").value("2026-04-14"))
                .andExpect(jsonPath("$.bills[1].openAmount").value("1000.5000"))
                .andExpect(jsonPath("$.openingStillOpen").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("1250.5000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("CR"))
                .andExpect(jsonPath("$.ageing.total").value("1250.5000"));
        UUID customer = UUID.fromString(stored(owner, "select id::text from party where code = 'CUS1'"));
        call(get("/api/v1/customers/" + customer + "/outstanding"), owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(1))
                .andExpect(jsonPath("$.invoices[0].docNo").value("C-1"))
                .andExpect(jsonPath("$.invoices[0].dueDate").value("2026-03-31"))
                .andExpect(jsonPath("$.openingStillOpen").value("0.0000"))
                .andExpect(jsonPath("$.totals.outstanding").value("300.0000"))
                .andExpect(jsonPath("$.totals.outstandingSide").value("DR"));
    }

    @Test
    void ledgerOpeningsAreImportedAndTheDrCrCheckAddsThemToTheParties() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impledger", "opening-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "impledgerb", "opening-terms");
        switchOn(owner);
        switchOn(other);
        addParty(owner, "SUPPLIER", "SUP1", "Anand Pharma");
        call(get("/api/v1/accounting/opening-balance-check"), owner).andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.anyRecorded").value(false));
        UUID bal = upload(owner, "opening_balances", "Type,Code,Amount,Dr or Cr\nSupplier,SUP1,1000,Cr\n");
        awaitStatus(owner, bal, "VALIDATED");
        approve(owner, bal);

        String csv = String.join("\n", "Code,Name,Group,Amount,Dr or Cr",
                "CASH,Cash in hand,Asset,400.50,Dr",           // 2 valid
                "BANK,Bank,asset,599.50,dr",                   // 3 valid
                "CAP,Capital,Capital and reserves,10,Cr",      // 4 valid
                "CASH,Other,Asset,1,Dr",                       // 5 repeats a code in the file
                "X1,Stock,Stuff,5,Dr",                         // 6 unknown group
                "X2,Zero,Asset,0,Dr",                          // 7 zero
                "X3,Side,Asset,5,",                            // 8 no side
                "bad code!,Name,Asset,5,Dr");                  // 9 bad code
        UUID job = upload(owner, "ledger_openings", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(3))
                .andExpect(jsonPath("$.errorRows").value(5));
        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse()
                .getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 6)].errors[*].code"))
                .containsExactly("ACCOUNTING_LEDGER_KIND_UNKNOWN");
        assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == 9)].errors[*].code"))
                .containsExactly("ACCOUNTING_LEDGER_CODE_INVALID");
        assertThat(count(owner, "select count(*) from ledger_account")).isZero();
        approve(owner, job);
        assertThat(count(owner, "select count(*) from ledger_account")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'LEDGER_ACCOUNT'")).isEqualTo(3);

        // Dr 1000.00 (cash + bank) against Cr 1010.00 (supplier 1000 + capital 10).
        call(get("/api/v1/accounting/opening-balance-check"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.total.debit").value("1000.0000"))
                .andExpect(jsonPath("$.total.credit").value("1010.0000"))
                .andExpect(jsonPath("$.parties.credit").value("1000.0000"))
                .andExpect(jsonPath("$.ledgerAccounts.debit").value("1000.0000"))
                .andExpect(jsonPath("$.difference").value("10.0000"))
                .andExpect(jsonPath("$.differenceSide").value("CR"))
                .andExpect(jsonPath("$.balanced").value(false));

        // Another business sees none of it, cannot see this job, and the check needs its permission.
        call(get("/api/v1/accounting/opening-balance-check"), other).andExpect(jsonPath("$.anyRecorded").value(false));
        call(get(URL + "/" + job), other).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/accounting/opening-balance-check").header("Authorization",
                staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        assertThat(count(other, "select count(*) from ledger_account")).isZero();
    }

    @Test
    void billAndLedgerImportsAreOffUntilTheBusinessSwitchesThemOn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impoff", "opening-terms");
        call(get(URL + "/types"), owner).andExpect(jsonPath("$[?(@.type == 'opening_bills')]").isEmpty())
                .andExpect(jsonPath("$[?(@.type == 'ledger_openings')]").isEmpty())
                .andExpect(jsonPath("$[?(@.type == 'opening_balances')]").isNotEmpty());
        call(get(URL + "/types/opening_bills/template"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORTS_TYPE_OFF"));
        byte[] file = "Code,Name,Group,Amount,Dr or Cr\nCASH,Cash,Asset,5,Dr\n".getBytes(StandardCharsets.UTF_8);
        mvc.perform(multipart(URL).file(new MockMultipartFile("file", "l.csv", "text/csv", file))
                .param("type", "ledger_openings").header("Authorization", owner.bearer()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMPORTS_TYPE_OFF"));
        switchOn(owner);
        call(get(URL + "/types"), owner).andExpect(jsonPath("$[?(@.type == 'opening_bills')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.type == 'ledger_openings')]").isNotEmpty());
    }

    @Test
    void outstandingBillsStayInsideTheirOwnBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "impbilla", "opening-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "impbillb", "opening-terms");
        switchOn(a);
        switchOn(b);
        addParty(a, "SUPPLIER", "SUP1", "Anand Pharma");
        UUID job = upload(b, "opening_bills", "Type,Code,Bill number,Bill date,Amount\nSupplier,SUP1,B-1,2026-03-20,10\n");
        awaitStatus(b, job, "VALIDATED");
        call(get(URL + "/" + job), b).andExpect(jsonPath("$.validRows").value(0));
        call(get(URL + "/" + job), a).andExpect(status().isNotFound());
        byte[] file = "Type,Code,Bill number,Bill date,Amount\nSupplier,SUP1,B-1,2026-03-20,10\n"
                .getBytes(StandardCharsets.UTF_8);
        mvc.perform(multipart(URL).file(new MockMultipartFile("file", "b.csv", "text/csv", file))
                .param("type", "opening_bills").header("Authorization", staffBearer(a, "BILLING_OPERATOR")))
                .andExpect(status().isForbidden());
        assertThat(count(a, "select count(*) from party_opening_bill")).isZero();
        assertThat(count(b, "select count(*) from party_opening_bill")).isZero();
    }

    @Test
    void openingStockBecomesBatchesAndLedgerMovements() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impstock", "opening-terms");
        addBranches(owner, "MAIN", "SEC");
        addItem(owner, "MED1", true);
        addItem(owner, "OFF1", false);
        String csv = String.join("\n", "Medicine code,Branch code,Batch number,Expiry,MRP,Purchase rate,Quantity",
                "MED1,MAIN,B1,12/2099,45.50,32,120",        // 2 valid
                "med1,sec,B1,2099-12-31,45.50,,10.5",       // 3 valid: other branch, no rate
                "MED1,MAIN,B1,12/2099,45.5,,5",             // 4 same batch as row 2
                "MED1,,B2,12/2099,10,,5",                   // 5 branch needed: two branches
                "NOPE,MAIN,B3,12/2099,10,,5",               // 6 unknown medicine
                "OFF1,MAIN,B3,12/2099,10,,5",               // 7 inactive medicine
                "MED1,MAIN,B4,01/2020,10,,5",               // 8 already expired
                "MED1,MAIN,B5,13/2099,10,,5",               // 9 bad expiry
                "MED1,MAIN,B6,12/2099,0,,5",                // 10 MRP 0
                "MED1,MAIN,B7,12/2099,10,,0");              // 11 quantity 0
        UUID job = upload(owner, "opening_stock", csv);
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(2))
                .andExpect(jsonPath("$.errorRows").value(8));
        String rows = call(get(URL + "/" + job + "/rows?status=ERROR"), owner).andReturn().getResponse()
                .getContentAsString();
        for (var e : java.util.Map.of(5, "INVENTORY_OPENING_BRANCH_REQUIRED", 6, "INVENTORY_OPENING_ITEM_UNKNOWN",
                7, "INVENTORY_OPENING_ITEM_UNKNOWN", 8, "INVENTORY_OPENING_EXPIRED", 9, "INVENTORY_OPENING_EXPIRY_INVALID",
                10, "INVENTORY_OPENING_MRP_INVALID", 11, "INVENTORY_OPENING_QTY_INVALID").entrySet()) {
            assertThat(JsonPath.<java.util.List<String>>read(rows, "$.items[?(@.rowNumber == " + e.getKey() + ")].errors[*].code"))
                    .containsExactly(e.getValue());
        }

        String etag = call(get(URL + "/" + job), owner).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), owner).andExpect(status().isAccepted());
        awaitStatus(owner, job, "COMPLETED");
        assertThat(count(owner, "select count(*) from batch")).isEqualTo(2);
        assertThat(stored(owner, "select expiry_date::text from batch where batch_no = 'B1' and mrp = 45.5 limit 1"))
                .isEqualTo("2099-12-31");
        assertThat(count(owner, "select count(*) from inventory_movement where movement_type = 'OPENING'")).isEqualTo(2);
        assertThat(stored(owner, "select sum(qty)::text from stock_balance")).isEqualTo("130.5000");
        // The ledger and the cache agree for every batch.
        assertThat(count(owner, """
                select count(*) from stock_balance s where s.qty <> (select coalesce(sum(m.qty_change), 0)
                  from inventory_movement m where m.batch_id = s.batch_id)""")).isZero();
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BATCH' and action = 'CREATE'"))
                .isEqualTo(2);

        // The same file again: every batch now exists.
        UUID again = upload(owner, "opening_stock", csv);
        awaitStatus(owner, again, "VALIDATED");
        call(get(URL + "/" + again), owner).andExpect(jsonPath("$.validRows").value(0));
    }

    @Test
    void openingStockOfAMedicineSoldLooseIsKeptInBaseUnits() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impunits", "opening-terms");
        addBranches(owner, "MAIN");
        addItem(owner, "STRIP1", true);
        addItem(owner, "NOCONV", true);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            UUID strip = Uuids.v7();
            UUID tablet = Uuids.v7();
            jdbc.update("""
                    insert into unit (id, tenant_id, code, name, created_at, updated_at)
                    values (?, ?, 'STR', 'Strip', now(), now()), (?, ?, 'TAB', 'Tablet', now(), now())""",
                    strip, owner.tenantId(), tablet, owner.tenantId());
            jdbc.update("""
                    insert into unit_conversion (id, tenant_id, from_unit_id, to_unit_id, factor, created_at, updated_at)
                    values (?, ?, ?, ?, 10, now(), now())""", Uuids.v7(), owner.tenantId(), strip, tablet);
            jdbc.update("update item set pack_unit_id = ?, loose_unit_id = ? where code = 'STRIP1'", strip, tablet);
            jdbc.update("update item set pack_unit_id = ?, loose_unit_id = ? where code = 'NOCONV'", tablet, strip);
            return null;
        });
        UUID job = upload(owner, "opening_stock", String.join("\n",
                "Medicine code,Batch number,Expiry,MRP,Purchase rate,Quantity",
                "STRIP1,B1,12/2099,45.50,32,12.5",
                "NOCONV,B1,12/2099,45.50,32,1"));
        awaitStatus(owner, job, "VALIDATED");
        call(get(URL + "/" + job), owner).andExpect(jsonPath("$.validRows").value(1))
                .andExpect(jsonPath("$.errorRows").value(1));
        String etag = call(get(URL + "/" + job), owner).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), owner).andExpect(status().isAccepted());
        awaitStatus(owner, job, "COMPLETED");
        assertThat(stored(owner, "select qty::text from stock_balance")).isEqualTo("125.0000");
        assertThat(stored(owner, "select purchase_rate::text || ' ' || landed_cost::text from batch"))
                .isEqualTo("32.0000 3.2000");
    }

    @Test
    void permissionsAndAnotherBusinessesData() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "impopena", "opening-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "impopenb", "opening-terms");
        addBranches(a, "MAIN");
        addItem(a, "MED1", true);
        addParty(a, "SUPPLIER", "SUP1", "Anand Pharma");
        // Business B cannot reach A's medicine, branch or party through a file.
        addBranches(b, "MAIN");
        UUID stock = upload(b, "opening_stock", "Medicine code,Batch number,Expiry,MRP,Quantity\nMED1,B1,12/2099,10,5\n");
        awaitStatus(b, stock, "VALIDATED");
        call(get(URL + "/" + stock), b).andExpect(jsonPath("$.validRows").value(0));
        UUID bal = upload(b, "opening_balances", "Type,Code,Amount,Dr or Cr\nSupplier,SUP1,10,Cr\n");
        awaitStatus(b, bal, "VALIDATED");
        call(get(URL + "/" + bal), b).andExpect(jsonPath("$.validRows").value(0));
        call(get(URL + "/" + stock), a).andExpect(status().isNotFound());

        // Opening stock needs inventory.opening.manage (not the accountant); balances need party.opening.manage.
        byte[] file = "Medicine code,Batch number,Expiry,MRP,Quantity\nMED1,B1,12/2099,10,5\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile csv = new MockMultipartFile("file", "s.csv", "text/csv", file);
        mvc.perform(multipart(URL).file(csv).param("type", "opening_stock").header("Authorization", staffBearer(a, "ADMIN")))
                .andExpect(status().isForbidden());
        call(get(URL + "/types"), a).andExpect(jsonPath("$[?(@.type == 'opening_stock')].allowed").value(true))
                .andExpect(jsonPath("$[?(@.type == 'opening_balances')].allowed").value(true));
        assertThat(count(a, "select count(*) from batch")).isZero();
    }

    @Test
    void theDataStepRecordsTheChosenPath() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impstep", "opening-terms");
        mvc.perform(post("/api/v1/onboarding/data").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"path\":\"SOMETHING\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_OPTION_INVALID"));
        mvc.perform(post("/api/v1/onboarding/data").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/onboarding/data").header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"path\":\"START_FRESH\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/onboarding").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.steps[?(@.code == 'DATA')].status").value("TODO"));
        mvc.perform(post("/api/v1/onboarding/data").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"path\":\"START_FRESH\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.steps[?(@.code == 'DATA')].status").value("DONE"));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ONBOARDING' and summary like 'Chose how%'"))
                .isEqualTo(1);
    }

    // ------------------------------------------------------------------ helpers

    private UUID upload(SignedUp who, String type, String csv) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "file.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        var result = mvc.perform(multipart(URL).file(file).param("type", type).header("Authorization", who.bearer()))
                .andReturn();
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(202);
        String res = result.getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private void awaitStatus(SignedUp who, UUID job, String wanted) throws Exception {
        String last = null;
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            String body = call(get(URL + "/" + job), who).andReturn().getResponse().getContentAsString();
            last = JsonPath.read(body, "$.status");
            if (wanted.equals(last)) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Job " + job + " is " + last + ", expected " + wanted);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void switchOn(SignedUp who) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'imports.opening_ledger_enabled', 'true', now())
                on conflict (tenant_id, key) do update set value = excluded.value""", who.tenantId()));
    }

    private void approve(SignedUp who, UUID job) throws Exception {
        String etag = call(get(URL + "/" + job), who).andReturn().getResponse().getHeader("ETag");
        call(post(URL + "/" + job + "/approve").header("If-Match", etag), who).andExpect(status().isAccepted());
        awaitStatus(who, job, "COMPLETED");
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private String stored(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, String.class));
    }

    private UUID addParty(SignedUp who, String type, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, code, name, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), type, code, name));
        return id;
    }

    private void addItem(SignedUp who, String code, boolean active) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), code, "Medicine " + code, active));
    }

    private void addBranches(SignedUp who, String... codes) {
        UUID company = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            for (String code : codes) {
                jdbc.update("""
                        insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                            city, state_code, created_at, updated_at)
                        values (?, ?, ?, ?, ?, false, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                        Uuids.v7(), who.tenantId(), company, "Shop " + code, code);
            }
            return null;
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
