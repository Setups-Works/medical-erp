package com.setupsworks.marunthagam.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.TreeSet;

import com.setupsworks.marunthagam.security.RequiresPermission;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import org.junit.jupiter.api.Test;

/**
 * JSON, request DTO, controller, service, mapper, entity, repository: who may use what. Checked for the resources already
 * moved to this flow; add each one to {@link #MOVED} when it moves, and drop the list when every module has.
 */
class RequestFlowTest {

    /** {@code module.Resource}: its controller is {@code ResourceController}, its service {@code ResourceService}. */
    private static final Set<String> MOVED = Set.of(
            "catalog.Barcode", "catalog.Brand", "catalog.BulkUpdate", "catalog.Bundle", "catalog.Category",
            "catalog.ColdChain", "catalog.Composition", "catalog.DrugReference", "catalog.DrugSchedule",
            "catalog.HsnChoice", "catalog.ItemAdd", "catalog.ItemDiscontinuation", "catalog.ItemEdit",
            "catalog.ItemExport", "catalog.ItemHistory", "catalog.ItemImage", "catalog.ItemList", "catalog.ItemMerge",
            "catalog.ItemProfile", "catalog.ItemSearch", "catalog.ItemSubstitute", "catalog.Manufacturer",
            "catalog.MedicineReference", "catalog.Rack", "catalog.Salt", "catalog.StorageCondition", "catalog.Unit",
            "catalog.UnitConversion",
            "compliance.BannedDrug", "compliance.CeilingPrice", "compliance.ControlledStock",
            "compliance.CustomerHealth", "compliance.Doctor", "compliance.LicenceRegister",
            "compliance.PatientHistory", "compliance.Pharmacist", "compliance.Prescription",
            "compliance.PrescriptionGate", "compliance.RegulatoryAudit", "compliance.RestrictedAlert",
            "compliance.Retention", "compliance.ScheduleRegister", "compliance.ScheduleX",
            "compliance.StockDestruction",
            "party.Credit", "party.Customer", "party.CustomerGroup", "party.GstinVerification", "party.LicenceScan",
            "party.PartyInterest", "party.PartyMerge", "party.PartyOptions", "party.PartyRegistration",
            "party.PartyRoleLink", "party.PartyTax", "party.PartyTerms", "party.PartyTransport",
            "party.PartyWhatsappConsent", "party.PaymentReminder", "party.Supplier",
            "pricing.DiscountPolicy", "pricing.FreeQtyScheme", "pricing.Offer", "pricing.PriceList",
            "pricing.PricingRule", "pricing.TradeScheme",
            "taxation.GstExtras", "taxation.GstRegistration", "taxation.GstReturn", "taxation.HsnRate",
            "taxation.HsnSummary", "taxation.InvoiceValidation", "taxation.RateChange", "taxation.TaxRate",
            "taxation.TransferInvoice",
            "payment.BankAccount", "payment.Cheque", "payment.ChequeBounce", "payment.CollectionSheet",
            "payment.CounterPayment", "payment.CustomerReceipt", "payment.GatewayPayment", "payment.PaymentGateway",
            "payment.SupplierBank", "payment.SupplierPayment",
            "returns.CustomerClaim", "returns.DebitNote", "returns.PurchaseReturn", "returns.RateNote",
            "returns.Replacement", "returns.ReturnInspection", "returns.SalesCreditNote", "returns.SalesReturn",
            "returns.SupplierClaim",
            "sales.CardTerminal", "sales.CashShift", "sales.ChallanParcel", "sales.CustomerSalesSetup",
            "sales.DeliveryChallan", "sales.DeliveryFleet", "sales.DispatchCheck", "sales.DistributorRate",
            "sales.DocumentMaster", "sales.EInvoiceManagement", "sales.EwayBill", "sales.GiftVoucher", "sales.Gsp",
            "sales.HeldBill", "sales.HomeDelivery", "sales.OfflineBill", "sales.OfflineCatalogue",
            "sales.OrderFulfilment", "sales.PosBill", "sales.PosCounter", "sales.PrintDesign", "sales.Quotation",
            "sales.RetailDashboard", "sales.SalesInvoice", "sales.SalesInvoicePrint", "sales.SalesOrder",
            "sales.SalesTarget", "sales.ServiceItem", "sales.SubStockist", "sales.WholesaleInvoice",
            "sales.WholesalePlanning",
            "accounting.AccountingIntegration", "accounting.BankDashboard", "accounting.Books",
            "accounting.BooksReport", "accounting.CashEntry", "accounting.Chart", "accounting.CommissionVoucher",
            "accounting.FinanceRegisters", "accounting.IncomeTax", "accounting.Journal", "accounting.OpeningCheck",
            "accounting.PartyAdjustment", "accounting.PostingRule", "accounting.YearClosing",
            "inventory.Aging", "inventory.BatchCategory", "inventory.Batch", "inventory.DamagedStock",
            "inventory.Expiry", "inventory.FastMoving", "inventory.InventoryDashboard", "inventory.LocationStock",
            "inventory.LowStock", "inventory.MrpRevision", "inventory.NonMoving", "inventory.Reallocation",
            "inventory.Reconciliation", "inventory.ReorderLevel", "inventory.StockAdjustment",
            "inventory.StockAdjustmentReason", "inventory.StockByCategory", "inventory.Stock", "inventory.StockCount",
            "inventory.StockJournal", "inventory.StockMovement", "inventory.StockReservation",
            "inventory.StockStatement", "inventory.StockTransfer", "inventory.StockVoucher", "inventory.Valuation");

    private static final String ROOT = "com.setupsworks.marunthagam.modules.";

    private static final JavaClasses MODULES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.setupsworks.marunthagam.modules");

    @Test
    void controllersUseNoEntityOrRepository() {
        noClasses().that(moved("web", "Controller")).should().dependOnClassesThat(
                resideInAnyPackage("..modules..domain..", "..modules..repository..", "..modules..mapper..")).check(MODULES);
    }

    @Test
    void servicesUseNoHttpSqlOrController() {
        noClasses().that(moved("service", "Service")).should().dependOnClassesThat(resideInAnyPackage(
                "org.springframework.http..", "org.springframework.web..", "org.springframework.jdbc..",
                "jakarta.servlet..", "..modules..web..")).check(MODULES);
    }

    @Test
    void everyMovedControllerNamesItsPermission() {
        Set<String> missing = new TreeSet<>();
        for (String resource : MOVED) {
            JavaClass controller = MODULES.get(name(resource, "web", "Controller"));
            boolean onEveryEndpoint = controller.getMethods().stream()
                    .filter(m -> m.isMetaAnnotatedWith(org.springframework.web.bind.annotation.RequestMapping.class))
                    .allMatch(m -> m.isAnnotatedWith(RequiresPermission.class));
            if (!controller.isAnnotatedWith(RequiresPermission.class) && !onEveryEndpoint) {
                missing.add(controller.getName());
            }
        }
        assertThat(missing).as("Controllers with an endpoint that names no permission").isEmpty();
    }

    private static DescribedPredicate<JavaClass> moved(String layer, String suffix) {
        return DescribedPredicate.describe("are a moved " + suffix,
                c -> MOVED.stream().anyMatch(r -> c.getName().equals(name(r, layer, suffix))));
    }

    private static String name(String resource, String layer, String suffix) {
        int dot = resource.indexOf('.');
        return ROOT + resource.substring(0, dot) + "." + layer + "." + resource.substring(dot + 1) + suffix;
    }
}
