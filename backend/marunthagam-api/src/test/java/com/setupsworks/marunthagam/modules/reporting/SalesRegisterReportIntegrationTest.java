package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * Sales, POS and sales-return registers and trends (RPT-02, ANX-06, ANX-07) on PostgreSQL 17: posted documents only,
 * grouping, filters, paging, CSV, permission and no leakage between businesses. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesRegisterReportIntegrationTest {

    private static final String URL = "/api/v1/reports/sales";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void registersGroupAndFilterPostedSalesOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "salesreg", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        money(owner, invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", ravi, null), "100", "5");
        money(owner, invoice(owner, b, b.branch2(), "INV-2", "2026-06-15", "POSTED", null, "Meena"), "300", "15");
        money(owner, invoice(owner, b, b.branch(), "INV-3", "2026-06-20", "CANCELLED", ravi, null), "999", "1");
        money(owner, invoice(owner, b, b.branch(), "INV-4", "2026-06-21", "DRAFT", ravi, null), "999", "1");

        call(get(URL + "/register?by=MONTH"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].key").value("2026-06"))
                .andExpect(jsonPath("$.items[0].total").value("315.0000"))
                .andExpect(jsonPath("$.items[1].tax").value("5.0000"));
        call(get(URL + "/register?by=DAY&to=2026-05-31"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].key").value("2026-05-10"));
        call(get(URL + "/register?by=CUSTOMER"), owner).andExpect(jsonPath("$.items[0].label").value("Meena"))
                .andExpect(jsonPath("$.items[1].label").value("Ravi Medicals"));
        call(get(URL + "/register?by=BRANCH"), owner).andExpect(jsonPath("$.items[0].label").value("Second shop"));
        call(get(URL + "/register?by=DOCTOR"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].bills").value(2));
        call(get(URL + "/register?by=USER&size=1&page=5"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(URL + "/bills").param("q", "ravi"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].docNo").value("INV-1"))
                .andExpect(jsonPath("$.items[0].total").value("105.0000"));
        call(get(URL + "/bills?branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "/shifts"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/returns"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        call(get(URL + "/register?by=WEEK"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/bills?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(URL + "/returns?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
        call(get(URL + "/trends?months=14"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_TREND_MONTHS_INVALID"));

        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        money(owner, invoice(owner, b, b.branch(), "INV-5", today, "POSTED", null, null), "200", "10");
        call(get(URL + "/trends?months=2"), owner).andExpect(jsonPath("$.months.length()").value(2))
                .andExpect(jsonPath("$.months[1].month").value(today.substring(0, 7)))
                .andExpect(jsonPath("$.months[1].sales").value("210.0000"));

        for (String path : new String[] { "/export/register?by=MONTH", "/export/bills", "/export/shifts",
                "/export/returns" }) {
            call(get(URL + path).header("Accept", "text/csv"), owner).andExpect(status().isOk());
        }
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "salesrega", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "salesregb", "items-terms");
        Books b = books(a);
        money(a, invoice(a, b, b.branch(), "INV-1", "2026-05-10", "POSTED", null, "Someone"), "100", "5");

        for (String path : new String[] { "/register?by=MONTH", "/bills", "/shifts", "/returns",
                "/bills?branchId=" + b.branch() }) {
            call(get(URL + path), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        }
        for (String role : new String[] { "BRANCH_MANAGER", "ACCOUNTANT", "AUDITOR" }) {
            mvc.perform(get(URL + "/bills").header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        String billing = staffBearer(a, "BILLING_OPERATOR");
        for (String path : new String[] { "/register?by=DAY", "/bills", "/shifts", "/returns", "/trends",
                "/export/bills" }) {
            mvc.perform(get(URL + path).header("Authorization", billing)).andExpect(status().isForbidden());
        }
        mvc.perform(get(URL + "/bills")).andExpect(status().isUnauthorized());
    }

    @Test
    void customerWiseSalesCompareThePeriodWithTheOneBeforeAndGiveEachCustomerAStatus() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "custsales", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "custsales2", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        UUID meena = party(owner, "Meena Stores");
        UUID sita = party(owner, "Sita Pharma");
        UUID nila = party(owner, "Nila Clinic");
        // The period is 1 to 30 June; the one before is 2 to 31 May.
        money(owner, invoice(owner, b, b.branch(), "P-1", "2026-05-10", "POSTED", ravi, null), "100", "0");
        money(owner, invoice(owner, b, b.branch(), "P-2", "2026-05-12", "POSTED", meena, null), "500", "0");
        money(owner, invoice(owner, b, b.branch(), "P-3", "2026-05-15", "POSTED", sita, null), "200", "0");
        money(owner, invoice(owner, b, b.branch(), "C-1", "2026-06-10", "POSTED", ravi, null), "300", "0");
        money(owner, invoice(owner, b, b.branch(), "C-2", "2026-06-11", "POSTED", meena, null), "100", "0");
        money(owner, invoice(owner, b, b.branch(), "C-3", "2026-06-12", "POSTED", nila, null), "250", "0");
        money(owner, invoice(owner, b, b.branch(), "C-4", "2026-06-13", "POSTED", null, null), "50", "0");
        money(owner, invoice(owner, b, b.branch(), "C-5", "2026-06-14", "CANCELLED", ravi, null), "999", "0");
        String url = URL + "/customers?from=2026-06-01&to=2026-06-30";

        call(get(url), owner).andExpect(status().isOk()).andExpect(jsonPath("$.previousFrom").value("2026-05-02")).andExpect(jsonPath("$.previousTo").value("2026-05-31"))
                .andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.summary.customers").value(3)).andExpect(jsonPath("$.summary.sales").value("700.00")).andExpect(jsonPath("$.summary.walkInSales").value("50.00"))
                .andExpect(jsonPath("$.summary.byStatus.GROWING").value(1)).andExpect(jsonPath("$.summary.byStatus.DECLINING").value(1)).andExpect(jsonPath("$.summary.byStatus.DORMANT").value(1)).andExpect(jsonPath("$.summary.byStatus.NEW").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Ravi Medicals")).andExpect(jsonPath("$.items[0].status").value("GROWING")).andExpect(jsonPath("$.items[0].changePct").value("200.00")).andExpect(jsonPath("$.items[0].sales").value("300.00"))
                .andExpect(jsonPath("$.items[0].previousSales").value("100.00")).andExpect(jsonPath("$.items[0].averageBill").value("300.00"))
                .andExpect(jsonPath("$.items[1].name").value("Nila Clinic")).andExpect(jsonPath("$.items[1].status").value("NEW")).andExpect(jsonPath("$.items[1].changePct").doesNotExist())
                .andExpect(jsonPath("$.items[2].name").value("Meena Stores")).andExpect(jsonPath("$.items[2].status").value("DECLINING")).andExpect(jsonPath("$.items[2].changePct").value("-80.00"))
                .andExpect(jsonPath("$.items[3].name").value("Sita Pharma")).andExpect(jsonPath("$.items[3].status").value("DORMANT")).andExpect(jsonPath("$.items[3].sales").value("0.00"));
        // The share is of what named customers bought (650): Ravi 300 is 46.15.
        call(get(url), owner).andExpect(jsonPath("$.items[0].sharePct").value("46.15"));
        call(get(url + "&status=dormant"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Sita Pharma"));
        call(get(url + "&q=rav"), owner).andExpect(jsonPath("$.items[0].name").value("Ravi Medicals"));
        call(get(url + "&size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.items[0].name").value("Meena Stores"));
        // Defaults and rules.
        call(get("/api/v1/reports/sales/customers"), owner).andExpect(status().isOk());
        call(get(url + "&status=BOGUS"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_CUSTOMER_STATUS_INVALID"));
        call(get(URL + "/customers?from=2026-07-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(URL + "/customers?from=2020-01-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_TOO_LARGE"));
        // The file: the same rows, audited.
        String csv = call(get(URL + "/customers/export?from=2026-06-01&to=2026-06-30").header("Accept", "text/csv"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains("Customer,Bills,Sales,Previous period,Change %,Share %,Average bill,Status").contains("Ravi Medicals,1,300.00,100.00,200.00,46.15,300.00,GROWING").contains("Sita Pharma,0,0.00,200.00");
        // Permissions and another business.
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        call(get(url), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.sales").value("0.00"));
    }

    @Test
    void manufacturerWiseReportMergesSalesReturnsStockAndExpiry() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mfrrep", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "mfrrep2", "items-terms");
        Books b = books(owner);
        UUID acme = manufacturer(owner, "Acme Pharma");
        UUID beta = manufacturer(owner, "Beta Labs");
        UUID a1 = itemOf(owner, "A1", "Acme tablet", acme);
        UUID a2 = itemOf(owner, "A2", "Acme syrup", acme);
        UUID b1 = itemOf(owner, "B1", "Beta capsule", beta);
        UUID n1 = itemOf(owner, "N1", "Unbranded drops", null);
        UUID i1 = invoice(owner, b, b.branch(), "M-1", "2026-06-10", "POSTED", null, "Walk");
        line(owner, b.branch(), i1, 1, a1, "X", "2030-01-01", "4", "1");
        line(owner, b.branch(), i1, 2, a2, "X", "2030-01-01", "2", "0");
        UUID i2 = invoice(owner, b, b.branch(), "M-2", "2026-06-11", "POSTED", null, "Walk");
        line(owner, b.branch(), i2, 1, b1, "X", "2030-01-01", "2", "0");
        line(owner, b.branch(), i2, 2, n1, "X", "2030-01-01", "1", "0");
        UUID i3 = invoice(owner, b, b.branch(), "M-3", "2026-06-12", "CANCELLED", null, "Walk");
        line(owner, b.branch(), i3, 1, a1, "X", "2030-01-01", "9", "0");
        salesReturn(owner, b, a1, "1");
        stockOf(owner, b.branch(), a1, "A1-OK", "current_date + 700", "10", "5");
        stockOf(owner, b.branch(), a1, "A1-OLD", "current_date - 30", "3", "5");
        stockOf(owner, b.branch(), b1, "B1-NEAR", "current_date + 20", "2", "10");
        stockOf(owner, b.branch2(), n1, "N1-OK", "current_date + 700", "1", "4");
        String url = "/api/v1/reports/manufacturers?from=2026-06-01&to=2026-06-30";

        call(get(url), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.items[0].name").value("Acme Pharma")).andExpect(jsonPath("$.items[0].soldAmount").value("20.00"))
                .andExpect(jsonPath("$.items[0].soldQty").value("7.00")).andExpect(jsonPath("$.items[0].returnedAmount").value("10.00")).andExpect(jsonPath("$.items[0].returnedQty").value("1.00")).andExpect(jsonPath("$.items[0].returnRatePct").value("50.00"))
                .andExpect(jsonPath("$.items[0].netAmount").value("10.00")).andExpect(jsonPath("$.items[0].stockValue").value("65.00")).andExpect(jsonPath("$.items[0].expiredValue").value("15.00")).andExpect(jsonPath("$.items[0].nearExpiryValue").value("0.00"))
                .andExpect(jsonPath("$.items[0].bills").value(1)).andExpect(jsonPath("$.items[1].name").value("Beta Labs")).andExpect(jsonPath("$.items[1].nearExpiryValue").value("20.00")).andExpect(jsonPath("$.items[1].returnRatePct").value("0.00"))
                .andExpect(jsonPath("$.items[2].name").value("No manufacturer")).andExpect(jsonPath("$.items[2].stockValue").value("4.00")).andExpect(jsonPath("$.items[2].manufacturerId").doesNotExist())
                .andExpect(jsonPath("$.totals.soldAmount").value("40.00")).andExpect(jsonPath("$.totals.returnedAmount").value("10.00")).andExpect(jsonPath("$.totals.netAmount").value("30.00")).andExpect(jsonPath("$.totals.stockValue").value("89.00"))
                .andExpect(jsonPath("$.totals.expiredValue").value("15.00")).andExpect(jsonPath("$.totals.nearExpiryValue").value("20.00")).andExpect(jsonPath("$.nearExpiryDays").value(90));
        // One branch only; search; paging; rules.
        call(get(url + "&branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].stockValue").value("4.00")).andExpect(jsonPath("$.items[0].soldAmount").value("0.00"));
        call(get(url + "&q=bet"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Beta Labs"));
        call(get(url + "&size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        call(get("/api/v1/reports/manufacturers"), owner).andExpect(status().isOk());
        call(get("/api/v1/reports/manufacturers?from=2026-07-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get("/api/v1/reports/manufacturers?from=2020-01-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_TOO_LARGE"));
        String csv = call(get("/api/v1/reports/manufacturers/export?from=2026-06-01&to=2026-06-30").header("Accept", "text/csv"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains("Manufacturer,Bills,Sold qty,Sold,Returned qty,Returned,Return rate %,Net sales,Stock qty,Stock value,Expired value,Near-expiry value").contains("Acme Pharma,1,7.00,20.00,1.00,10.00,50.00,10.00,13.00,65.00,15.00,0.00");
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "INVENTORY_MANAGER"))).andExpect(status().isOk());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        call(get(url), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totals.stockValue").value("0.00"));
    }

    @Test
    void staffPerformanceByPersonSalesmanAndOutletWithDiscountsReturnsAndCancellations() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "staffperf", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "staffperf2", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        UUID meena = party(owner, "Meena Stores");
        UUID s1 = salesman(owner, "S1", "Arun");
        UUID s2 = salesman(owner, "S2", "Bala");
        setup(owner, ravi, s1);
        setup(owner, meena, s2);
        AppUser staff = staffUser(owner, "PHARMACIST");
        UUID i1 = invoice(owner, b, b.branch(), "SP-1", "2026-06-10", "POSTED", ravi, null);
        priced(owner, i1, "110", "10", "100", owner.userId());
        UUID i2 = invoice(owner, b, b.branch(), "SP-2", "2026-06-11", "POSTED", meena, null);
        priced(owner, i2, "200", "0", "200", staff.getId());
        UUID i3 = invoice(owner, b, b.branch(), "SP-3", "2026-06-12", "POSTED", ravi, null);
        priced(owner, i3, "50", "0", "50", owner.userId());
        UUID i4 = invoice(owner, b, b.branch(), "SP-4", "2026-06-13", "CANCELLED", ravi, null);
        priced(owner, i4, "300", "0", "300", owner.userId());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            String reason = jdbc.queryForObject("select code from lookup_option where list_code = 'sales_return_reason' limit 1", String.class);
            jdbc.update("insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, party_id, reason_code, status, grand_total, posted_at, created_by, created_at, updated_at) values (?, ?, ?, ?, 'SR-9', '2026-06-20', ?, ?, 'POSTED', 40, now(), ?, now(), now())",
                    Uuids.v7(), owner.tenantId(), b.branch(), b.fy(), ravi, reason, owner.userId());
            return null;
        });
        String url = "/api/v1/reports/staff-performance?from=2026-06-01&to=2099-01-01&by=";

        call(get(url.replace("2099-01-01", "2026-12-31") + "USER"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totals.bills").value(3)).andExpect(jsonPath("$.totals.sales").value("350.00")).andExpect(jsonPath("$.totals.averageBill").value("116.67"))
                .andExpect(jsonPath("$.totals.discount").value("10.00")).andExpect(jsonPath("$.totals.returned").value("40.00")).andExpect(jsonPath("$.totals.cancelledValue").value("300.00"))
                .andExpect(jsonPath("$.items[0].sales").value("200.00")).andExpect(jsonPath("$.items[0].bills").value(1)).andExpect(jsonPath("$.items[0].cancelled").value(0))
                .andExpect(jsonPath("$.items[1].bills").value(2)).andExpect(jsonPath("$.items[1].sales").value("150.00")).andExpect(jsonPath("$.items[1].averageBill").value("75.00")).andExpect(jsonPath("$.items[1].discount").value("10.00"))
                .andExpect(jsonPath("$.items[1].discountPct").value("6.25")).andExpect(jsonPath("$.items[1].returns").value(1)).andExpect(jsonPath("$.items[1].returned").value("40.00")).andExpect(jsonPath("$.items[1].cancelled").value(1)).andExpect(jsonPath("$.items[1].cancelledValue").value("300.00"));
        call(get(url.replace("2099-01-01", "2026-12-31") + "SALESMAN"), owner).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].name").value("Bala")).andExpect(jsonPath("$.items[1].name").value("Arun")).andExpect(jsonPath("$.items[1].returns").value(1)).andExpect(jsonPath("$.items[1].cancelled").value(1));
        call(get(url.replace("2099-01-01", "2026-12-31") + "BRANCH"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Main shop")).andExpect(jsonPath("$.items[0].bills").value(3));
        call(get(url.replace("2099-01-01", "2026-12-31") + "SALESMAN&q=aru"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(url.replace("2099-01-01", "2026-12-31") + "BRANCH&branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/reports/staff-performance/counters?from=2026-06-01&to=2026-12-31"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/reports/staff-performance?by=TEAM"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_STAFF_BY_INVALID"));
        call(get("/api/v1/reports/staff-performance?by=USER&from=2026-07-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get("/api/v1/reports/staff-performance?by=USER&from=2020-01-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_TOO_LARGE"));
        String csv = call(get("/api/v1/reports/staff-performance/export?by=SALESMAN&from=2026-06-01&to=2026-12-31").header("Accept", "text/csv"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains("Salesman,Bills,Sales,Average bill,Discount,Discount %,Returns,Returned,Cancelled bills,Cancelled value").contains("Arun,2,150.00,75.00,10.00,6.25,1,40.00,1,300.00");
        mvc.perform(get(url + "USER")).andExpect(status().isUnauthorized());
        mvc.perform(get(url.replace("2099-01-01", "2026-12-31") + "USER").header("Authorization", staffBearer(owner, "BRANCH_MANAGER"))).andExpect(status().isOk());
        mvc.perform(get(url.replace("2099-01-01", "2026-12-31") + "USER").header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        call(get(url.replace("2099-01-01", "2026-12-31") + "USER"), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totals.sales").value("0.00"));
    }

    @Test
    void salesmanReportWorksOutCommissionOnNetSalesOfTheCustomersAssignedToEachSalesman() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "salesmanrep", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "salesmanrep2", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        UUID meena = party(owner, "Meena Stores");
        UUID sita = party(owner, "Sita Pharma");
        UUID arun = salesman(owner, "S1", "Arun");
        UUID bala = salesman(owner, "S2", "Bala");
        UUID chitra = salesman(owner, "S3", "Chitra");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("update salesman set commission_percent = 5 where id = ?", arun);
            jdbc.update("update salesman set commission_percent = 10, is_active = false where id = ?", chitra);
            return null;
        });
        setup(owner, ravi, arun);
        setup(owner, meena, bala);
        priced(owner, invoice(owner, b, b.branch(), "SM-1", "2026-06-10", "POSTED", ravi, null), "110", "10", "100", owner.userId());
        priced(owner, invoice(owner, b, b.branch(), "SM-2", "2026-06-11", "POSTED", meena, null), "200", "0", "200", owner.userId());
        priced(owner, invoice(owner, b, b.branch(), "SM-3", "2026-06-12", "POSTED", ravi, null), "50", "0", "50", owner.userId());
        priced(owner, invoice(owner, b, b.branch(), "SM-4", "2026-06-13", "POSTED", sita, null), "30", "0", "30", owner.userId());
        priced(owner, invoice(owner, b, b.branch(), "SM-5", "2026-06-14", "CANCELLED", ravi, null), "999", "0", "999", owner.userId());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            String reason = jdbc.queryForObject("select code from lookup_option where list_code = 'sales_return_reason' limit 1", String.class);
            jdbc.update("insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, party_id, reason_code, status, taxable_total, grand_total, posted_at, created_by, created_at, updated_at) values (?, ?, ?, ?, 'SR-8', '2026-06-20', ?, ?, 'POSTED', 40, 40, now(), ?, now(), now())",
                    Uuids.v7(), owner.tenantId(), b.branch(), b.fy(), ravi, reason, owner.userId());
            return null;
        });
        String url = "/api/v1/reports/salesmen?from=2026-06-01&to=2026-12-31";

        call(get(url), owner).andExpect(status().isOk()).andExpect(jsonPath("$.commissionOn").value("TAXABLE")).andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.totals.bills").value(4)).andExpect(jsonPath("$.totals.sales").value("380.00"))
                .andExpect(jsonPath("$.totals.returned").value("40.00")).andExpect(jsonPath("$.totals.netSales").value("340.00")).andExpect(jsonPath("$.totals.commission").value("5.50"))
                .andExpect(jsonPath("$.items[0].name").value("Bala")).andExpect(jsonPath("$.items[0].netSales").value("200.00")).andExpect(jsonPath("$.items[0].commission").value("0.00")).andExpect(jsonPath("$.items[0].commissionPercent").doesNotExist())
                .andExpect(jsonPath("$.items[1].name").value("Arun")).andExpect(jsonPath("$.items[1].customers").value(1)).andExpect(jsonPath("$.items[1].bills").value(2)).andExpect(jsonPath("$.items[1].sales").value("150.00")).andExpect(jsonPath("$.items[1].returned").value("40.00"))
                .andExpect(jsonPath("$.items[1].netSales").value("110.00")).andExpect(jsonPath("$.items[1].commissionPercent").value("5.00")).andExpect(jsonPath("$.items[1].commission").value("5.50"))
                .andExpect(jsonPath("$.items[2].name").value("No salesman")).andExpect(jsonPath("$.items[2].sales").value("30.00")).andExpect(jsonPath("$.items[3].name").value("Chitra")).andExpect(jsonPath("$.items[3].active").value(false)).andExpect(jsonPath("$.items[3].netSales").value("0.00"));
        call(get(url + "&activeOnly=true"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(url + "&q=aru"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Arun"));
        call(get(url + "&size=3&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        call(get("/api/v1/reports/salesmen"), owner).andExpect(status().isOk());
        call(get("/api/v1/reports/salesmen?from=2026-07-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        String csv = call(get("/api/v1/reports/salesmen/export?from=2026-06-01&to=2026-12-31").header("Accept", "text/csv"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains("Code,Salesman,Commission %,Customers,Bills,Sales,Returned,Net sales,Commission").contains("S1,Arun,5.00,1,2,150.00,40.00,110.00,5.50");
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "BRANCH_MANAGER"))).andExpect(status().isOk());
        mvc.perform(get(url).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        call(get(url), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totals.commission").value("0.00"));
    }

    @Test
    void salesPerformanceComparesCustomersSalesmenMedicinesAndSuppliersWithThePeriodBefore() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "salesperf", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "salesperf2", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        UUID meena = party(owner, "Meena Stores");
        UUID sita = party(owner, "Sita Pharma");
        UUID arun = salesman(owner, "S1", "Arun");
        UUID bala = salesman(owner, "S2", "Bala");
        setup(owner, ravi, arun);
        setup(owner, meena, bala);
        setup(owner, sita, bala);
        UUID para = item(owner, "P1", "Paracetamol 500");
        UUID cetri = item(owner, "C1", "Cetirizine 10");
        // The period is 1 to 30 June; the one before is 2 to 31 May.
        UUID p1 = invoice(owner, b, b.branch(), "SP-1", "2026-05-10", "POSTED", ravi, null);
        money(owner, p1, "100", "0");
        line(owner, b.branch(), p1, 1, cetri, "X", "2030-01-01", "1", "0");
        money(owner, invoice(owner, b, b.branch(), "SP-2", "2026-05-12", "POSTED", meena, null), "500", "0");
        money(owner, invoice(owner, b, b.branch(), "SP-3", "2026-05-15", "POSTED", sita, null), "200", "0");
        UUID c1 = invoice(owner, b, b.branch(), "SP-4", "2026-06-10", "POSTED", ravi, null);
        money(owner, c1, "300", "0");
        line(owner, b.branch(), c1, 1, para, "Y", "2030-01-01", "2", "0");
        money(owner, invoice(owner, b, b.branch(), "SP-5", "2026-06-11", "POSTED", meena, null), "100", "0");
        money(owner, invoice(owner, b, b.branch2(), "SP-6", "2026-06-12", "POSTED", null, "Kumar"), "60", "0");
        money(owner, invoice(owner, b, b.branch(), "SP-7", "2026-06-13", "POSTED", null, null), "40", "0");
        money(owner, invoice(owner, b, b.branch(), "SP-8", "2026-06-14", "CANCELLED", ravi, null), "999", "0");
        UUID acme = supplier(owner, "Acme Distributors");
        UUID beta = supplier(owner, "Beta Distributors");
        purchase(owner, b, acme, "PU-1", "2026-05-05", "POSTED", "1000");
        purchase(owner, b, acme, "PU-2", "2026-06-05", "POSTED", "1100");
        purchase(owner, b, beta, "PU-3", "2026-05-06", "POSTED", "400");
        purchase(owner, b, beta, "PU-4", "2026-06-06", "REVERSED", "400");
        String base = "/api/v1/reports/sales-performance";
        String range = "&from=2026-06-01&to=2026-06-30";

        // Customers: walk-in is a figure, not a row; a typed name is a row without a record.
        String customers = base + "?view=CUSTOMER" + range;
        call(get(customers), owner).andExpect(status().isOk()).andExpect(jsonPath("$.previousFrom").value("2026-05-02")).andExpect(jsonPath("$.previousTo").value("2026-05-31")).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.summary.amount").value("500.00")).andExpect(jsonPath("$.summary.previousAmount").value("800.00")).andExpect(jsonPath("$.summary.changePct").value("-37.50"))
                .andExpect(jsonPath("$.summary.unassignedAmount").value("40.00")).andExpect(jsonPath("$.summary.active").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Ravi Medicals")).andExpect(jsonPath("$.items[0].id").value(ravi.toString())).andExpect(jsonPath("$.items[0].status").value("GROWING")).andExpect(jsonPath("$.items[0].changeAmount").value("200.00"))
                .andExpect(jsonPath("$.items[2].name").value("Kumar")).andExpect(jsonPath("$.items[2].id").doesNotExist()).andExpect(jsonPath("$.items[2].status").value("NEW"));
        call(get(customers + "&status=dormant"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Sita Pharma")).andExpect(jsonPath("$.items[0].changeAmount").value("-200.00"));
        call(get(customers + "&q=meen"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].status").value("DECLINING")).andExpect(jsonPath("$.summary.byStatus.GROWING").value(0)).andExpect(jsonPath("$.summary.amount").value("500.00"));
        call(get(customers + "&branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(customers + "&size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        // Salesmen: Bala had 700 and now 100; bills with no salesman are one figure.
        call(get(base + "?view=SALESMAN" + range), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].name").value("Arun")).andExpect(jsonPath("$.items[0].status").value("GROWING"))
                .andExpect(jsonPath("$.items[1].name").value("Bala")).andExpect(jsonPath("$.items[1].previousAmount").value("700.00")).andExpect(jsonPath("$.items[1].status").value("DECLINING")).andExpect(jsonPath("$.summary.unassignedAmount").value("100.00"));
        // Medicines and suppliers.
        call(get(base + "?view=PRODUCT" + range), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].code").value("P1")).andExpect(jsonPath("$.items[0].status").value("NEW"))
                .andExpect(jsonPath("$.items[1].code").value("C1")).andExpect(jsonPath("$.items[1].status").value("DORMANT"));
        call(get(base + "?view=VENDOR" + range), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].name").value("Acme Distributors")).andExpect(jsonPath("$.items[0].status").value("STEADY"))
                .andExpect(jsonPath("$.items[0].changePct").value("10.00")).andExpect(jsonPath("$.items[1].status").value("DORMANT"));
        // Defaults and rules.
        call(get(base + "?view=customer"), owner).andExpect(status().isOk());
        call(get(base + "?view=BOGUS"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_PERFORMANCE_VIEW_INVALID"));
        call(get(customers + "&status=BOGUS"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_PERFORMANCE_STATUS_INVALID"));
        call(get(customers + "&q=a"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
        call(get(base + "?view=CUSTOMER&from=2026-07-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(base + "?view=CUSTOMER&from=2020-01-01&to=2026-06-01"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_TOO_LARGE"));
        String csv = call(get(base + "/export?view=VENDOR" + range).header("Accept", "text/csv"), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains("Code,Supplier,Invoices,Purchases,Previous period,Change,Change %,Share %,Average,Status").contains("Acme Distributors,1,1100.00,1000.00,100.00,10.00,100.00,1100.00,STEADY");
        // Each view has its own permission; another business sees nothing.
        mvc.perform(get(customers)).andExpect(status().isUnauthorized());
        String stock = staffBearer(owner, "INVENTORY_MANAGER");
        mvc.perform(get(base + "?view=VENDOR").header("Authorization", stock)).andExpect(status().isOk());
        for (String view : new String[] { "CUSTOMER", "SALESMAN" }) {
            mvc.perform(get(base + "?view=" + view).header("Authorization", stock)).andExpect(status().isForbidden());
            mvc.perform(get(base + "/export?view=" + view).header("Authorization", stock)).andExpect(status().isForbidden());
        }
        for (String view : new String[] { "CUSTOMER", "SALESMAN", "PRODUCT", "VENDOR" }) {
            call(get(base + "?view=" + view + range), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.amount").value("0.00"));
        }
    }

    private UUID supplier(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'SUPPLIER', ?, true, now(), now())", id, who.tenantId(), name));
        return id;
    }

    private void purchase(SignedUp who, Books books, UUID supplier, String docNo, String date, String status, String grand) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, supplier_invoice_no, supplier_invoice_date, status, taxable_total, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric, now(), now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), docNo, date, supplier, "S-" + docNo, date, status, grand, grand));
    }

    private void priced(SignedUp who, UUID invoice, String gross, String discount, String grand, UUID by) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update sales_invoice set gross_total = ?::numeric, discount_total = ?::numeric, grand_total = ?::numeric, taxable_total = ?::numeric, created_by = ? where id = ?", gross, discount, grand, grand, by, invoice));
    }

    private UUID salesman(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into salesman (id, tenant_id, code, name, is_active, created_at, updated_at) values (?, ?, ?, ?, true, now(), now())", id, who.tenantId(), code, name));
        return id;
    }

    private void setup(SignedUp who, UUID party, UUID salesman) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into customer_sales_setup (tenant_id, party_id, salesman_id, created_at, updated_at) values (?, ?, ?, now(), now())", who.tenantId(), party, salesman));
    }

    private AppUser staffUser(SignedUp owner, String role) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), UUID.randomUUID() + "@staff.test", passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
    }

    private UUID manufacturer(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, true, now(), now())", id, who.tenantId(), name));
        return id;
    }

    private UUID itemOf(SignedUp who, String code, String name, UUID manufacturer) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into item (id, tenant_id, code, name, hsn_code, manufacturer_id, is_active, created_at, updated_at) values (?, ?, ?, ?, '3004', ?, true, now(), now())", id, who.tenantId(), code, name, manufacturer));
        return id;
    }

    private void stockOf(SignedUp who, UUID branch, UUID item, String batchNo, String expirySql, String qty, String cost) {
        UUID batch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, ?, " + expirySql + ", 20, ?::numeric, 'ACTIVE', now(), now())", batch, who.tenantId(), branch, item, batchNo, cost);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, ?::numeric, now(), now())", batch, who.tenantId(), branch, qty);
            return null;
        });
    }

    private void salesReturn(SignedUp who, Books books, UUID item, String qty) {
        UUID ret = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            String reason = jdbc.queryForObject("select code from lookup_option where list_code = 'sales_return_reason' limit 1", String.class);
            jdbc.update("insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, reason_code, status, posted_at, created_at, updated_at) values (?, ?, ?, ?, 'SR-1', '2026-06-20', ?, 'POSTED', now(), now(), now())", ret, who.tenantId(), books.branch(), books.fy(), reason);
            jdbc.update("insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, line_total, created_at, updated_at) values (?, ?, ?, ?, 1, ?, 'snapshot', ?::numeric, 10, 5, 10, 10.5, now(), now())", Uuids.v7(), who.tenantId(), books.branch(), ret, item, qty);
            return null;
        });
    }

    private void money(SignedUp who, UUID invoice, String taxable, String tax) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                update sales_invoice set gross_total = ?::numeric, taxable_total = ?::numeric,
                    cgst_total = ?::numeric, grand_total = ?::numeric + ?::numeric where id = ?""",
                taxable, taxable, tax, taxable, tax, invoice));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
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

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, '3004', true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

    /** One invoice header with zero money; the lines carry the figures this report reads. */
    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status, UUID party,
            String customerName) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, status, gross_total, discount_total, taxable_total, cgst_total, sgst_total,
                    round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, 0, 0, 0, 0, 0, 0, 0, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, party, customerName, status,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(LocalDate.parse(date).atTime(12, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String batchNo, String expiry,
            String qty, String free) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_no,
                    expiry_date, qty, free_qty, rate, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'snapshot', ?, ?::date, ?::numeric, ?::numeric, 10, 5, 10, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, batchNo, expiry, qty, free));
    }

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
