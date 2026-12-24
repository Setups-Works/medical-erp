package com.setupsworks.marunthagam.modules.reporting.service;

import java.util.List;

import com.setupsworks.marunthagam.common.export.ExportSource;
import com.setupsworks.marunthagam.modules.catalog.api.ItemExports;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The reports and the master the Export centre lists (ADM-07). Each is the module's own download behind {@link ExportSource}, so the permission, the row cap and the audit entry are the report's own.
 * A module that wants its data in the centre adds a bean like these; the centre needs no change.
 */
@Configuration(proxyBeanMethods = false)
class ReportExportSourceConfig {

    private static final String SALES = "Sales";
    private static final String MONEY = "Money";
    private static final List<String> RANGE = List.of("from", "to", "branchId", "q");

    @Bean
    ExportSource salesBillsSource(SalesRegisterReportService sales) {
        return ExportSource.of("sales-bills", "Bill-wise sales register", SALES, false, SalesRegisterReportService.EXPORT, RANGE,
                (p, s) -> sales.exportBills(p.uuid("branchId"), p.date("from"), p.date("to"), p.text("q"), s));
    }

    @Bean
    ExportSource salesReturnsSource(SalesRegisterReportService sales) {
        return ExportSource.of("sales-returns", "Sales returns register", SALES, false, SalesRegisterReportService.EXPORT, RANGE,
                (p, s) -> sales.exportReturns(p.uuid("branchId"), p.date("from"), p.date("to"), p.text("q"), s));
    }

    @Bean
    ExportSource customerSalesSource(CustomerSalesService customers) {
        return ExportSource.of("customer-sales", "Customer-wise sales", SALES, false, SalesRegisterReportService.EXPORT, RANGE,
                (p, s) -> customers.export(p.uuid("branchId"), p.date("from"), p.date("to"), p.text("q"), null, s));
    }

    @Bean
    ExportSource manufacturerSalesSource(ManufacturerReportService manufacturers) {
        return ExportSource.of("manufacturer-sales", "Manufacturer-wise sales and stock", SALES, false, "reporting.manufacturer.export", RANGE,
                (p, s) -> manufacturers.export(p.uuid("branchId"), p.date("from"), p.date("to"), p.text("q"), s));
    }

    @Bean
    ExportSource staffPerformanceSource(StaffPerformanceReportService staff) {
        return ExportSource.of("staff-performance", "Staff performance", SALES, false, "reporting.staff.export", RANGE,
                (p, s) -> staff.export("USER", p.uuid("branchId"), p.date("from"), p.date("to"), p.text("q"), s));
    }

    @Bean
    ExportSource salesmanCommissionSource(SalesmanReportService salesmen) {
        return ExportSource.of("salesman-commission", "Salesman report with commission", SALES, false, "reporting.salesman.export", RANGE,
                (p, s) -> salesmen.export(p.uuid("branchId"), p.date("from"), p.date("to"), p.text("q"), null, s));
    }

    @Bean
    ExportSource outstandingCustomersSource(PartyBalancesExportService balances) {
        return ExportSource.of("outstanding-customers", "Customer outstanding", MONEY, false, PartyBalancesExportService.EXPORT, List.of("asOf", "q"),
                (p, s) -> balances.export(false, p.text("q"), p.date("asOf"), false, s));
    }

    @Bean
    ExportSource outstandingSuppliersSource(PartyBalancesExportService balances) {
        return ExportSource.of("outstanding-suppliers", "Supplier outstanding", MONEY, false, PartyBalancesExportService.EXPORT, List.of("asOf", "q"),
                (p, s) -> balances.export(true, p.text("q"), p.date("asOf"), false, s));
    }

    @Bean
    ExportSource itemsSource(ItemExports items) {
        return ExportSource.of("items", "Medicines (item master)", "Masters", true, "catalog.item.export", List.of("q"), (p, s) -> items.export(p.text("q"), s));
    }
}
