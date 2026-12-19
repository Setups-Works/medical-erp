export { ApiError, createApiClient, isApiError, type ApiClient, type ApiClientConfig, type Body, type DownloadedFile, type FieldError, type Paths, type Response, type TokenResponse } from "./client";
export type { BranchDetails, Branches, BranchView, SignupOptions } from "./overrides";
import type { components as Built } from "./generated/meno-api";

/** Schema aliases so features never hand-write request or response types (AGENTS.md rule 9). */
type S = Built["schemas"];
export type MeResponse = S["MeResponse"];
export type UserView = S["UserView"];
export type SignupRequest = S["SignupRequest"];
export type VerificationStatus = S["Status"];
export type Option = S["Option"];
export type OnboardingOptions = S["Options"];
export type SettingInfo = S["SettingInfo"];
export type Checklist = S["Checklist"];
export type StepStatus = S["StepStatus"];
export type BusinessProfile = S["BusinessProfile"];
export type BusinessRequest = S["BusinessRequest"];
export type CompanyDetails = S["Details"];
export type CompanyRequest = S["CompanyRequest"];
export type Licences = S["Licences"];
export type LicencesRequest = S["LicencesRequest"];
export type BranchRequest = S["BranchRequest"];
export type Books = S["Books"];
export type BooksRequest = S["BooksRequest"];
export type Readiness = S["Readiness"];
export type ReadinessCheck = S["Check"];
export type GstinView = S["GstinView"];
export type ResetPasswordRequest = S["ResetPasswordRequest"];
export type ImportTemplatesOverview = S["TemplatesOverview"];
export type ImportTemplateView = S["TemplateView"];
export type ImportColumnView = S["ColumnView"];
export type ImportLookupEntry = S["LookupEntry"];
export type ImportRecentJobView = S["RecentJobView"];
export type ImportValidationResult = S["ValidationResultView"];
export type ImportTemplateRowError = S["RowError"];
export type TeamOptions = S["TeamOptions"];
export type TeamRoleOption = S["RoleOption"];
export type TeamBranchOption = S["BranchOption"];
export type TeamInvitation = S["TeamInvitation"];
export type TeamInvitationPage = S["TeamInvitationPage"];
export type TeamInvitationRequest = S["TeamInvitationRequest"];
export type StaffUser = S["StaffUser"];
export type StaffUserPage = S["StaffUserPage"];
export type UserAdminOptions = S["UserAdminOptions"];
export type UserRoleOption = S["UserRoleOption"];
export type UserAccessRequest = S["UserAccessRequest"];
export type RoleSummary = S["RoleSummary"];
export type RoleDetail = S["RoleDetail"];
export type NewRoleRequest = S["NewRoleRequest"];
export type RenameRoleRequest = S["RenameRoleRequest"];
export type RolePermissionsRequest = S["RolePermissionsRequest"];
export type PermissionCatalogue = S["PermissionCatalogue"];
export type PermissionModule = S["PermissionModule"];
export type PermissionEntry = S["PermissionEntry"];
export type RoleColumn = S["RoleColumn"];
// audit report (PLT-12)
export type AuditEntry = S["AuditEntry"];
export type AuditEntryPage = S["AuditEntryPage"];
export type AuditOptions = S["AuditOptions"];
// activity timeline (DSH-07)
export type ActivityItem = S["ActivityItem"];
export type ActivityPage = S["ActivityPage"];
export type ActivityOptions = S["ActivityOptions"];
// firms (PLT-02) and branch settings (PLT-03)
export type FirmView = S["FirmView"];
export type FirmPage = S["FirmPage"];
export type FirmOptions = S["FirmOptions"];
export type FirmRequest = S["FirmRequest"];
export type NewFirmRequest = S["NewFirmRequest"];
// company profile (/admin/company)
export type CompanyProfileView = S["CompanyProfileView"];
export type CompanyProfileOptions = S["CompanyProfileOptions"];
export type CompanyProfileRequest = S["CompanyProfileRequest"];
export type BranchSettingsView = S["BranchSettingsView"];
export type BranchSettingsPage = S["BranchPage"];
export type BranchSettingsOptions = S["BranchOptions"];
export type BranchSettingsRequest = S["BranchSettingsRequest"];
export type NewBranchRequest = S["NewBranchRequest"];
export type BranchLicencesRequest = S["BranchLicencesRequest"];
// medicine master (CAT-01)
export type ItemSummary = S["ItemSummary"];
export type ItemPage = S["ItemPage"];
export type ItemListOptions = S["ItemListOptions"];
export type ItemDetail = S["ItemDetail"];
export type DiscontinuedItem = S["DiscontinuedItem"];
export type DiscontinuedPage = S["DiscontinuedPage"];
export type DiscontinueRequest = S["DiscontinueRequest"];
export type ReplacementItem = S["ReplacementItem"];
export type ItemFormOptions = S["ItemFormOptions"];
export type ItemUpdateRequest = S["ItemUpdateRequest"];
export type ItemCreateRequest = S["ItemCreateRequest"];
export type ItemAddOptions = S["AddOptions"];
export type MedicineReferenceSearch = S["ReferenceSearch"];
export type MedicineReferenceHit = S["ReferenceHit"];
export type MedicineReferenceProduct = S["ReferenceProduct"];
export type ItemCreated = S["Created"];
export type ItemProfile = S["ItemProfile"];
export type ItemHsnTax = S["HsnTax"];
export type BarcodeView = S["BarcodeView"];
export type LabelOptions = S["LabelOptions"];
export type LabelSize = S["LabelSize"];
export type LabelField = S["LabelField"];
export type BarcodePage = S["BarcodePage"];
export type ItemBarcodes = S["ItemBarcodes"];
// categories, therapeutic classes and storage conditions (CAT-06)
export type Category = S["Category"];
export type NewCategoryRequest = S["NewCategoryRequest"];
export type CategoryUpdateRequest = S["CategoryUpdateRequest"];
export type StorageCondition = S["StorageCondition"];
export type StorageConditionRequest = S["StorageConditionRequest"];
// cold-chain medicines storage report (INV-14)
export type ColdChainItem = S["ColdChainItem"];
export type ColdChainPage = S["ColdChainPage"];
// warehouses of a branch (MKT-06, CAT-27)
export type Warehouse = S["Warehouse"];
export type LocationStockPage = S["LocationStockPage"];
export type LocationLine = S["LocationLine"];
export type LocationTotal = S["LocationTotal"];
export type LocationMoveRequest = S["LocationMoveRequest"];
export type LocationMoveView = S["LocationMoveView"];
export type WarehouseRequest = S["WarehouseRequest"];
// drug classification (CAT-03)
export type DrugSchedule = S["DrugSchedule"];
export type DrugScheduleList = S["DrugScheduleList"];
export type ScheduleRuleRequest = S["ScheduleRuleRequest"];
// manufacturer / marketer master (CAT-16)
export type Manufacturer = S["Manufacturer"];
export type ManufacturerPage = S["ManufacturerPage"];
export type ManufacturerRequest = S["ManufacturerRequest"];
// brand master (CAT-16)
export type Brand = S["Brand"];
export type BrandPage = S["BrandPage"];
export type BrandOptions = S["BrandOptions"];
export type NewBrandRequest = S["NewBrandRequest"];
export type BrandUpdateRequest = S["BrandUpdateRequest"];
// generic / salt master and compositions (CAT-15)
export type Salt = S["Salt"];
export type SaltPage = S["SaltPage"];
export type SaltOptions = S["SaltOptions"];
export type NewSaltRequest = S["NewSaltRequest"];
export type SaltUpdateRequest = S["SaltUpdateRequest"];
export type Composition = S["Composition"];
export type CompositionLine = S["CompositionLine"];
export type CompositionPage = S["CompositionPage"];
export type NewCompositionRequest = S["NewCompositionRequest"];
export type CompositionLineRequest = S["CompositionLineRequest"];
// unit master (CAT-17)
export type Unit = S["Unit"];
export type UnitPage = S["UnitPage"];
export type NewUnitRequest = S["NewUnitRequest"];
export type UnitUpdateRequest = S["UnitUpdateRequest"];
export type ItemSubstitutes = S["ItemSubstitutes"];
export type Substitute = S["Substitute"];
export type SubstituteSource = S["SubstituteSource"];
export type NewUnitConversionRequest = S["NewUnitConversionRequest"];
export type UnitConversion = S["UnitConversion"];
export type UnitConversionChain = S["UnitConversionChain"];
export type UnitConversionList = S["UnitConversionList"];
export type ConversionUnit = S["ConversionUnit"];
// document masters (DOC-04)
export type DocumentMaster = S["DocumentMaster"];
export type DocumentMasterPage = S["DocumentMasterPage"];
export type NewDocumentMasterRequest = S["NewDocumentMasterRequest"];
export type DocumentMasterUpdateRequest = S["DocumentMasterUpdateRequest"];
// number series (PLT-05)
export type NumberSeries = S["NumberSeries"];
export type NumberSeriesPage = S["NumberSeriesPage"];
export type NumberSeriesOptions = S["NumberSeriesOptions"];
export type NewNumberSeriesRequest = S["NewNumberSeriesRequest"];
export type NumberSeriesUpdateRequest = S["NumberSeriesUpdateRequest"];
// settings home (PLT-13): business settings and role discount limits
export type SettingsPage = S["SettingsPage"];
export type SettingGroup = S["SettingGroup"];
export type SettingItem = S["SettingItem"];
export type SaveSettingsRequest = S["SaveSettingsRequest"];
export type RoleDiscountLimit = S["RoleDiscountLimit"];
export type DiscountLimitRequest = S["DiscountLimitRequest"];
// suppliers (PTY-01)
export type Supplier = S["SupplierSummary"];
export type SupplierDetail = S["SupplierDetail"];
export type PurchaseInvoiceRow = S["PurchaseInvoiceRow"];
export type PurchaseInvoiceSummary = S["PurchaseInvoiceSummary"];
// customer ledger (PTY-06)
export type CustomerLedger = S["CustomerLedgerPage"];
export type CustomerLedgerEntry = S["CustomerLedgerEntry"];
// supplier ledger (PTY-06)
export type SupplierLedger = S["SupplierLedgerPage"];
export type SupplierLedgerEntry = S["SupplierLedgerEntry"];
export type SupplierLedgerBucket = S["SupplierLedgerBucket"];
// supplier outstanding (PTY-06 + ACC-09)
export type SupplierOutstanding = S["SupplierOutstandingPage"];
export type SupplierOutstandingBill = S["SupplierOutstandingBill"];
export type SupplierOutstandingBucket = S["SupplierOutstandingBucket"];
// customer outstanding (PTY-06 + ACC-09, customer side)
export type CustomerOutstanding = S["CustomerOutstandingPage"];
export type CustomerOutstandingInvoice = S["CustomerOutstandingInvoice"];
export type CustomerOutstandingBucket = S["CustomerOutstandingBucket"];

// customer history, "customer 360" (CRM-01)
export type CustomerHistorySummary = S["CustomerHistorySummary"];
export type CustomerHistoryCustomer = S["CustomerHistoryCustomer"];
export type CustomerHistoryFigures = S["CustomerHistoryFigures"];
export type CustomerHistoryOutstanding = S["CustomerHistoryOutstanding"];
export type CustomerHistoryRefill = S["CustomerHistoryRefill"];
export type CustomerHistoryRefillItem = S["CustomerHistoryRefillItem"];
export type CustomerHistoryAccess = S["CustomerHistoryAccess"];
export type CustomerHistoryBill = S["CustomerHistoryBill"];
export type CustomerHistoryBillPage = S["CustomerHistoryBillPage"];
export type CustomerHistoryReturn = S["CustomerHistoryReturn"];
export type CustomerHistoryReturnPage = S["CustomerHistoryReturnPage"];
export type CustomerHistoryPrescription = S["CustomerHistoryPrescription"];
export type CustomerHistoryDoctor = S["CustomerHistoryDoctor"];
export type CustomerHistoryPrescriptionPage = S["CustomerHistoryPrescriptionPage"];

// Supplier payments (ACC-02)
export type SupplierPaymentOptions = S["SupplierPaymentOptions"];
export type SupplierPaymentMode = S["SupplierPaymentMode"];
export type SupplierPaymentPage = S["SupplierPaymentPage"];
export type SupplierPaymentSummaryRow = S["SupplierPaymentSummaryRow"];
export type SupplierPaymentTotals = S["SupplierPaymentTotals"];
export type SupplierPaymentDetail = S["SupplierPaymentDetail"];
export type SupplierPaymentAllocationRow = S["SupplierPaymentAllocationRow"];
export type RecordSupplierPaymentRequest = S["RecordSupplierPaymentRequest"];
export type ReverseSupplierPaymentRequest = S["ReverseSupplierPaymentRequest"];
export type SalesInvoiceSummary = S["SalesInvoiceSummary"];
export type SalesInvoicePage = S["SalesInvoicePage"];
export type SalesInvoiceTotals = S["SalesInvoiceTotals"];
export type SalesInvoiceAction = S["SalesInvoiceAction"];
export type SalesInvoiceDetail = S["SalesInvoiceDetail"];
export type SalesInvoiceDetailLine = S["SalesInvoiceDetailLine"];
export type SalesInvoiceDetailCustomer = S["SalesInvoiceDetailCustomer"];
export type SalesInvoiceDetailTotals = S["SalesInvoiceDetailTotals"];
export type SalesInvoiceDetailAction = S["SalesInvoiceDetailAction"];
// sales returns history (RET-01)
export type SalesReturnSummary = S["SalesReturnSummary"];
export type SalesReturnPage = S["SalesReturnPage"];
export type SalesReturnTotals = S["SalesReturnTotals"];
export type SalesReturnAction = S["SalesReturnAction"];
export type SalesReturnDetail = S["SalesReturnDetail"];
export type SalesReturnLine = S["SalesReturnLine"];
export type SalesReturnOptions = S["SalesReturnOptions"];
export type SalesReturnCreateRequest = S["SalesReturnCreateRequest"];
export type SalesReturnLineRequest = S["SalesReturnLineRequest"];
export type ReturnableInvoice = S["ReturnableInvoice"];
export type ReturnableInvoiceDetail = S["ReturnableInvoiceDetail"];
export type ReturnableInvoiceLine = S["ReturnableInvoiceLine"];
// return inspection (RET-08)
export type ReturnInspectionLine = S["ReturnInspectionLine"];
export type ReturnInspectionPage = S["ReturnInspectionPage"];
export type ReturnInspectionSummary = S["ReturnInspectionSummary"];
export type ReturnInspectionOptions = S["ReturnInspectionOptions"];
export type ReturnInspectionResultOption = S["ReturnInspectionResultOption"];
export type ReturnInspectionRequest = S["ReturnInspectionRequest"];
export type SalesCreditNoteSummary = S["SalesCreditNoteSummary"];
export type SalesCreditNotePage = S["SalesCreditNotePage"];
export type SalesCreditNoteTotals = S["SalesCreditNoteTotals"];
export type SalesCreditNoteAction = S["SalesCreditNoteAction"];
export type SalesCreditNoteDetail = S["SalesCreditNoteDetail"];
export type SalesCreditNoteOptions = S["SalesCreditNoteOptions"];
export type PurchaseItemRow = S["PurchaseItemRow"];
export type SupplierPrice = S["SupplierPrice"];
// purchase orders (PUR-01)
export type PurchaseOrderSummary = S["OrderSummary"];
export type PurchaseOrderPage = S["OrderPage"];
export type PurchaseOrderDetail = S["OrderDetail"];
export type PurchaseReturnSummary = S["ReturnSummary"];
export type PurchaseReturnPage = S["ReturnPage"];
export type PurchaseReturnDetail = S["ReturnDetail"];
export type PurchaseReturnLine = S["ReturnLine"];
export type PurchaseReturnOptions = S["ReturnOptions"];
export type DebitNoteSummary = S["DebitNoteSummary"];
export type DebitNotePage = S["DebitNotePage"];
export type DebitNoteDetail = S["DebitNoteDetail"];
export type PurchaseOrderLine = S["OrderLine"];
export type PurchaseOrderOptions = S["OrderOptions"];
export type PurchaseOrderRequest = S["PurchaseOrderCreateRequest"];
export type SupplierPage = S["SupplierPage"];
// customers and retailers (PTY-02, PTY-03)
export type Customer = S["CustomerSummary"];
export type CustomerDetail = S["CustomerDetail"];
export type InventoryDashboard = S["InventoryDashboard"];
export type InventoryTile = S["InventoryTile"];
// stock overview (RPT-04, INV-10)
export type StockLine = S["StockLine"];
export type StockPage = S["StockPage"];
export type StockBatch = S["StockBatch"];
export type StockBatches = S["StockBatches"];
export type StockMovement = S["StockMovement"];
export type StockMovementPage = S["StockMovementPage"];
export type FreeQtyScheme = S["FreeQtyScheme"];
export type FreeQtySchemePage = S["FreeQtySchemePage"];
// Trade schemes (PRC-05, PRC-10, WHS-08)
export type TradeScheme = S["TradeScheme"];
export type TradeSchemePage = S["TradeSchemePage"];
export type TradeSchemeEvaluation = S["SchemeEvaluation"];
export type BatchStockLine = S["BatchStockLine"];
export type BatchStockPage = S["BatchStockPage"];
export type StockBranch = S["StockBranch"];
// One batch (INV-01, INV-02, INV-20)
export type BatchDetail = S["BatchDetail"];
export type SameBatch = S["SameBatch"];
export type BatchMovement = S["BatchMovement"];
export type BatchMovementPage = S["BatchMovementPage"];
export type BatchStatusRequest = S["BatchStatusRequest"];
export type RecallLine = S["RecallLine"];
export type RecallPage = S["RecallPage"];
export type MovementPage = S["MovementPage"];
export type MovementEntry = S["MovementEntry"];
export type MovementSummary = S["MovementSummary"];
export type PurchaseDashboard = S["PurchaseDashboard"];
export type PurchaseTile = S["PurchaseTile"];
export type NotificationItem = S["NotificationView"];
export type NotificationPage = S["NotificationPage"];
export type AlertRule = S["AlertRuleView"];
export type AlertRuleList = S["AlertRuleList"];
export type ReportCentre = S["ReportCentre"];
export type ReportCentreReport = S["ReportCentreReport"];
export type ReportCentreFilter = S["ReportCentreFilter"];
export type EmailSettings = S["EmailSettingView"];
export type EmailTestResult = S["EmailTestResult"];
export type RetailDashboard = S["RetailDashboard"];
export type RetailTile = S["RetailTile"];
export type Plan = S["Plan"];
export type PlanRequest = S["PlanRequest"];
export type PlatformDashboard = S["PlatformDashboard"];
export type PlatformBusiness = S["Business"];
export type PlatformBusinessPage = S["BusinessPage"];
export type PlatformSubscriptionView = S["BusinessSubscription"];
export type PlatformSubscription = S["Subscription"];
export type PlatformPlanOption = S["PlanOption"];
export type PlatformSubscriptionRequest = S["AssignRequest"];
export type PlatformReasonRequest = S["ReasonRequest"];
export type FinanceDashboard = S["FinanceDashboard"];
export type FinanceTile = S["FinanceTile"];
export type ImportMappingRequest = S["ImportMappingRequest"];
export type PartyDiscountsRequest = S["PartyDiscountsRequest"];
export type PartyTransportDefaults = S["PartyTransportDefaults"];
export type PartyTransportDefaultsRequest = S["PartyTransportDefaultsRequest"];
export type PurchaseEntryRequest = S["PurchaseEntryRequest"];
export type PurchaseEntryDetail = S["PurchaseEntryDetail"];
export type LedgerRequest = S["LedgerRequest"];
export type LedgerView = S["LedgerView"];
export type LedgerBook = S["LedgerBook"];
export type TrialRow = S["TrialRow"];
export type RateContractRequest = S["ContractRequest"];
export type RateContractView = S["ContractView"];
export type ReorderRow = S["ReorderRow"];
export type ReorderSuggestions = S["ReorderSuggestions"];
export type ShortBookRequest = S["ShortBookRequest"];
export type ShortBookEntry = S["ShortBookEntry"];
export type WholesaleDashboard = S["WholesaleDashboard"];
export type WholesaleTile = S["WholesaleTile"];
export type CustomerPage = S["CustomerPage"];
// prescription compliance vault (CMP-03, SEC-17)
export type PrescriptionSummary = S["PrescriptionSummary"];
export type PrescriptionPage = S["PrescriptionPage"];
export type PrescriptionDetail = S["PrescriptionDetail"];
export type PrescriptionOptions = S["PrescriptionOptions"];
export type PrescriptionBillingView = S["PrescriptionBillingView"];
export type PrescriptionBillingLine = S["PrescriptionBillingLine"];
export type PrescriptionBillingInvoice = S["PrescriptionBillingInvoice"];
export type PrescriptionAttachment = S["AttachmentSummary"];
export type PrescriptionPolicy = S["VaultPolicy"];
export type PrescriptionCaptureRequest = S["CaptureRequest"];
export type PrescriptionLegalHoldRequest = S["LegalHoldRequest"];

export type InvitationView = S["InvitationPreview"];
export type AcceptInvitationRequest = S["AcceptInvitationRequest"];
// platform (MENO staff realm, ADR-0020) and reference data (PLT-22)
export type PlatformSession = S["PlatformSession"];
export type PlatformStaff = S["PlatformStaff"];
export type PlatformLoginRequest = S["PlatformLoginRequest"];
export type ReferenceDataset = S["ReferenceDataset"];
export type ReferenceLoad = S["ReferenceLoad"];
export type ReferenceProblem = S["ReferenceProblem"];
export type PincodeInfo = S["PincodeInfo"];
// Add supplier / Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24)
export type PartyOptions = S["PartyOptions"];
export type PartyCreateRequest = S["PartyCreateRequest"];
export type PartyCreated = S["PartyCreated"];
export type PartyProfileView = S["PartyProfileView"];
export type IfscInfo = S["IfscInfo"];
// GST configuration (GST-09): tax rates, HSN rates, registrations
export type GstRegistration = S["GstRegistration"];
export type GstRegistrationList = S["GstRegistrationList"];
export type TaxRate = S["TaxRate"];
export type TaxRatePage = S["TaxRatePage"];
export type NewTaxRateRequest = S["NewTaxRateRequest"];
export type TaxRateEndDateRequest = S["TaxRateEndDateRequest"];
export type HsnRate = S["HsnRate"];
export type HsnRatePage = S["HsnRatePage"];
export type RateChange = S["RateChange"];
export type RateChangeLine = S["RateChangeLine"];
export type RateChangePage = S["RateChangePage"];
export type RateChangePreview = S["RateChangePreview"];
export type RateChangeRequest = S["RateChangeRequest"];
export type RateChangeSummary = S["RateChangeSummary"];
export type RateChangeTotals = S["RateChangeTotals"];
export type NewHsnRateRequest = S["NewHsnRateRequest"];
export type HsnRateEndDateRequest = S["HsnRateEndDateRequest"];
// import centre (imports, PLT-16 / ADM-06)
export type ImportTypeView = S["ImportTypeView"];
export type ImportSourceView = S["ImportSourceView"];
export type ImportSourcesView = S["ImportSourcesView"];
export type ImportColumn = S["ImportColumn"];
export type ImportJobView = S["ImportJobView"];
export type ImportJobPage = S["ImportJobPage"];
export type ImportRowView = S["ImportRowView"];
export type ImportRowPage = S["ImportRowPage"];
export type ImportRowError = S["ImportRowError"];
// purchase history report (reporting, RPT-03: all suppliers)
export type PurchaseReportInvoicePage = S["PurchaseReportInvoicePage"];
export type PurchaseReportInvoiceRow = S["PurchaseReportInvoiceRow"];
export type PurchaseReportItemPage = S["PurchaseReportItemPage"];
export type PurchaseReportItemRow = S["PurchaseReportItemRow"];
export type MyAlerts = S["MyAlerts"];
export type RoleAlerts = S["RoleAlerts"];
export type CustomerGroup = S["CustomerGroup"];
export type CustomerGroupRequest = S["CustomerGroupRequest"];
export type PartyTerms = S["PartyTerms"];
export type OpeningBalanceRequest = S["OpeningBalanceRequest"];
export type BankAccount = S["BankAccount"];
export type BankAccountUpdateRequest = S["BankAccountUpdateRequest"];
export type NewBankAccountRequest = S["NewBankAccountRequest"];
export type SupplierBank = S["SupplierBank"];
export type SupplierBankRequest = S["SupplierBankRequest"];
export type PartyTaxRequest = S["PartyTaxRequest"];
export type DiscountItemRow = S["DiscountItemRow"];
export type DiscountUserRow = S["DiscountUserRow"];
export type BatchSalesRow = S["BatchSalesRow"];
export type BatchRecipientRow = S["BatchRecipientRow"];
export type SalesReportItemRow = S["SalesReportItemRow"];
export type SalesReportItemPage = S["SalesReportItemPage"];
export type PurchaseReportSupplierPage = S["PurchaseReportSupplierPage"];
export type PurchaseReportSupplierRow = S["PurchaseReportSupplierRow"];
// invoice validation (GST-11)
export type InvoiceCheck = S["InvoiceCheck"];
export type InvoiceCheckPage = S["InvoiceCheckPage"];
export type InvoiceCheckDetail = S["InvoiceCheckDetail"];
export type HsnSummary = S["HsnSummary"];
export type HsnSummaryRow = S["HsnSummaryRow"];
export type HsnSummaryTotals = S["HsnSummaryTotals"];
export type HsnSummaryOptions = S["HsnSummaryOptions"];
export type IssueView = S["IssueView"];
export type LineCheck = S["LineCheck"];
export type MastersCheck = S["MastersCheck"];
export type PartyIssue = S["PartyIssue"];
export type PurchaseReportTotals = S["PurchaseReportTotals"];
// goods received notes (PUR-03)
export type GoodsReceiptSummary = S["GoodsReceiptSummary"];
export type GoodsReceiptPage = S["GoodsReceiptPage"];
export type GoodsReceiptDetail = S["GoodsReceiptDetail"];
export type GoodsReceiptLine = S["GoodsReceiptLine"];
export type GoodsReceiptOptions = S["GoodsReceiptOptions"];
export type GoodsReceiptRequest = S["GoodsReceiptCreateRequest"];
// racks (CAT-07), expiry dashboard (INV-05) and stock adjustments (INV-07)
export type Bundle = S["Bundle"];
export type BundleComponent = S["BundleComponent"];
export type BundlePage = S["BundlePage"];
export type BundleOptions = S["BundleOptions"];
export type NewBundleRequest = S["NewBundleRequest"];
export type BundleUpdateRequest = S["BundleUpdateRequest"];
export type ItemBundles = S["ItemBundles"];
export type Rack = S["Rack"];
export type RackPage = S["RackPage"];
export type NewRackRequest = S["NewRackRequest"];
export type RackUpdateRequest = S["RackUpdateRequest"];
// batch categories (IJX-03)
export type BatchCategory = S["BatchCategory"];
export type BatchCategoryPage = S["BatchCategoryPage"];
export type BatchCategoryCreateRequest = S["BatchCategoryCreateRequest"];
export type BatchCategoryUpdateRequest = S["BatchCategoryUpdateRequest"];
export type ExpiryPage = S["ExpiryPage"];
export type ExpiryBatch = S["ExpiryBatch"];
export type DamagedLine = S["DamagedLine"];
export type ExpirySummary = S["ExpirySummary"];
export type ExpiryAction = S["ExpiryAction"];
export type AdjustmentPage = S["AdjustmentPage"];
// low stock + reorder levels (INV-06), stock valuation (INV-10), stock reconciliation (INV-12)
export type LowStockPage = S["LowStockPage"];
export type LowStockLine = S["LowStockLine"];
export type LowStockSummary = S["LowStockSummary"];
export type ReorderLevel = S["ReorderLevel"];
export type ReorderLevelPage = S["ReorderLevelPage"];
export type ReorderLevelRequest = S["ReorderLevelRequest"];
export type ValuationPage = S["ValuationPage"];
export type ValuationLine = S["ValuationLine"];
export type ValuationTotals = S["ValuationTotals"];
export type ReconciliationPage = S["ReconciliationPage"];
export type ReconciliationSummary = S["ReconciliationSummary"];
export type DriftLine = S["DriftLine"];
export type ReconciliationRun = S["ReconciliationRun"];
export type ReconciliationRunPage = S["ReconciliationRunPage"];
export type AdjustmentSummary = S["AdjustmentSummary"];
export type AdjustmentView = S["AdjustmentView"];
export type AdjustmentLine = S["LineView"];
export type NewAdjustmentRequest = S["NewAdjustmentRequest"];
export type AdjustmentReason = S["ReasonView"];
export type PickableBatch = S["PickableBatch"];
export type PickableBatchPage = S["PickableBatchPage"];
export type Device = S["DeviceView"];
export type DevicePage = S["DevicePage"];
export type DeviceOptions = S["DeviceOptions"];
export type DeviceBranchOption = S["DeviceBranchOption"];
export type DeviceRequest = S["DeviceRequest"];
export type DeviceUpdateRequest = S["DeviceUpdateRequest"];
export type PaperSizeOption = S["PaperSizeOption"];
export type PrinterProfile = S["PrinterProfileView"];
export type PrinterProfilePage = S["PrinterProfilePage"];
export type PrinterProfileRequest = S["PrinterProfileRequest"];
export type PrinterProfileUpdateRequest = S["PrinterProfileUpdateRequest"];
export type Counter = S["CounterView"];
export type CounterPage = S["CounterPage"];
export type CounterRequest = S["CounterRequest"];
export type CounterUpdateRequest = S["CounterUpdateRequest"];
export type DeviceCounterRequest = S["DeviceCounterRequest"];
export type PracticeView = S["PracticeView"];
export type PracticeSessionView = S["PracticeSessionView"];
export type PracticeStepView = S["PracticeStepView"];
// Set-up help (AUT-14): call request, support access consent, what support did.
export type HelpView = S["HelpView"];
export type HelpCallRequestView = S["HelpCallRequestView"];
export type HelpCallRequestBody = S["HelpCallRequestBody"];
export type HelpSupportGrantView = S["HelpSupportGrantView"];
export type HelpSupportAccessBody = S["HelpSupportAccessBody"];
export type HelpSupportEventView = S["HelpSupportEventView"];
export type HelpSupportEventPage = S["HelpSupportEventPage"];
export type HelpPartnerView = S["HelpPartnerView"];
export type HelpLimitsView = S["HelpLimitsView"];

// feature flags, channels and desktop releases (PLT-39)
export type PlatformFlag = S["PlatformFlag"];
export type PlatformFlagOverride = S["PlatformFlagOverride"];
export type PlatformTenant = S["PlatformTenant"];
export type DesktopRelease = S["DesktopRelease"];
export type PlatformChange = S["PlatformChange"];
export type PlatformChoice = S["PlatformChoice"];
export type PlatformReleaseOptions = S["PlatformReleaseOptions"];
export type ResolvedFlags = S["ResolvedFlags"];
// Suspended (held) bills (POS-09): GET /api/v1/sales/held-bills, /{id}, POST hold, POST /{id}/discard
export type HeldBillSummary = S["HeldBillSummary"];
export type HeldBillPage = S["HeldBillPage"];
export type HeldBillDetail = S["HeldBillDetail"];
export type HeldBillLine = S["HeldBillLine"];
export type HeldBillAction = S["HeldBillAction"];
export type HeldBillLimits = S["HeldBillLimits"];
export type HeldBillHoldRequest = S["HeldBillHoldRequest"];
export type HeldBillLineRequest = S["HeldBillLineRequest"];
export type SupplierClaimSummary = S["SupplierClaimSummary"];
export type SupplierClaimPage = S["SupplierClaimPage"];
export type SupplierClaimDetail = S["SupplierClaimDetail"];
export type SupplierClaimLine = S["SupplierClaimLine"];
export type SupplierClaimOptions = S["SupplierClaimOptions"];
export type SupplierClaimRequest = S["SupplierClaimCreateRequest"];
export type CustomerClaimSummary = S["CustomerClaimSummary"];
export type CustomerClaimPage = S["CustomerClaimPage"];
export type CustomerClaimDetail = S["CustomerClaimDetail"];
export type CustomerClaimLine = S["CustomerClaimLine"];
export type CustomerClaimOptions = S["CustomerClaimOptions"];
export type CustomerClaimRequest = S["CustomerClaimCreateRequest"];

// doctor master (PTY-05, PTY-32)
export type Doctor = S["Doctor"];
export type DoctorPage = S["DoctorPage"];
export type DoctorOptions = S["DoctorOptions"];
export type DoctorRequest = S["DoctorRequest"];

// pharmacist master (CMP-04)
export type Pharmacist = S["Pharmacist"];
export type PharmacistPage = S["PharmacistPage"];
export type PharmacistOptions = S["PharmacistOptions"];
export type PharmacistRequest = S["PharmacistRequest"];

// NPPA / DPCO ceiling prices and the advisory MRP check (CMP-12)
export type CeilingEntry = S["CeilingEntry"];
export type CeilingEntryPage = S["CeilingEntryPage"];
export type CeilingOptions = S["CeilingOptions"];
export type CeilingBatchResult = S["CeilingBatchResult"];
export type CeilingMrpCheckPage = S["CeilingMrpCheckPage"];
export type NewCeilingPriceRequest = S["NewCeilingPriceRequest"];
// banned and recalled drugs (CAT-12, CMP-06)
export type BannedDrug = S["BannedDrug"];
export type BannedDrugPage = S["BannedDrugPage"];
export type BannedDrugOptions = S["BannedDrugOptions"];
export type BannedDrugCheck = S["BannedDrugCheck"];
export type BannedDrugRequest = S["BannedDrugRequest"];
export type BannedDrugLiftRequest = S["BannedDrugLiftRequest"];
// restricted medicine alerts (CMP-09)
export type RestrictedAlertRow = S["RestrictedAlertRow"];
export type RestrictedAlertPage = S["RestrictedAlertPage"];
export type RestrictedAlertOptions = S["RestrictedAlertOptions"];
export type RestrictedAlertCheck = S["RestrictedAlertCheck"];
export type RestrictedAlertWarning = S["RestrictedAlertWarning"];
export type RestrictedAlertSummary = S["RestrictedAlertSummary"];

// merge purchase orders (PUR-19)
export type PendingOrderLine = S["PendingOrderLine"];
export type PendingOrderLinePage = S["PendingOrderLinePage"];

export type PurchaseReturnRequest = S["PurchaseReturnCreateRequest"];
export type CustomerHealth = S["Health"];
export type CustomerHealthStatus = S["HealthStatus"];
export type CustomerHealthRequest = S["HealthRequest"];
export type PartyInterestView = S["PartyInterestTermsView"];
export type CustomerInterestReport = S["CustomerInterestReport"];
export type PartyRoleLinkView = S["PartyRoleLinkView"];
export type PartyNetPosition = S["PartyNetPosition"];
export type CustomerSalesSetup = S["SalesSetup"];
export type CustomerSalesSetupRequest = S["SalesSetupRequest"];

// Party merge (PTY-31)
export type PartyMergeCandidate = S["PartyMergeCandidate"];
export type PartyMergePreview = S["PartyMergePreview"];
export type PartyMergeResult = S["PartyMergeResult"];
export type LicenseState = S["LicenseState"];
export type LicenseLimits = S["LicenseLimits"];
export type LicensePlan = S["LicensePlan"];

// Customer credit limit (PTY-07)
export type CreditListPage = S["CreditListPage"];
export type CreditListRow = S["CreditListRow"];
export type CreditListLimits = S["CreditListLimits"];
export type CreditListSummary = S["CreditListSummary"];
export type CreditListOverride = S["CreditListOverride"];
export type CreditOverride = S["CreditOverride"];
export type CreditTerms = S["CreditTerms"];
export type CreditHistoryEntry = S["CreditHistoryEntry"];

// security assurance and monitoring (PLT-44, SEC-07)
export type SecurityAlert = S["SecurityAlert"];
export type SecurityCertificationView = S["SecurityCertificationView"];
export type SecurityCheck = S["SecurityCheck"];
export type SecurityChoice = S["SecurityChoice"];
export type SecurityControl = S["SecurityControl"];
export type SecurityFinding = S["SecurityFinding"];
export type SecurityIncidentView = S["SecurityIncidentView"];
export type SecurityOptions = S["SecurityOptions"];
export type SecurityOverview = S["SecurityOverview"];
export type SecurityRetention = S["SecurityRetention"];
export type SecurityReviewDetail = S["SecurityReviewDetail"];
export type SecurityReviewSummary = S["SecurityReviewSummary"];
export type SecurityRule = S["SecurityRule"];
export type SecuritySetting = S["SecuritySetting"];
export type SecuritySeverity = S["SecuritySeverity"];
// counter billing (/sales/pos, sales /api/v1/pos)
export type PosOptions = S["PosOptions"];
export type PosItems = S["PosItems"];
export type PosItem = S["PosItem"];
export type PosQuote = S["PosQuote"];
export type PosTotals = S["PosTotals"];
export type PosBill = S["PosBill"];
export type PosBillRequest = S["PosBillRequest"];
export type PosLineRequest = S["PosLineRequest"];
export type PosPaymentRequest = S["PosPaymentRequest"];
