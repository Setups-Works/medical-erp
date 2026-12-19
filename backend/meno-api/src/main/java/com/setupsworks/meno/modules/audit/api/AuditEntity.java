package com.setupsworks.meno.modules.audit.api;

/**
 * The kind of record an audit entry is about. Stored by name in {@code audit_log.entity_type}; the label is what the
 * Audit report shows. Add a value when a module audits a new kind of record; never rename one.
 */
public enum AuditEntity {
    USER("Person"),
    AUDIT_LOG("Audit log"),
    AUDIT_STREAM("Audit stream"),
    ROLE("Role"),
    PERMISSION("Permission"),
    INVITATION("Invitation"),
    BUSINESS("Business"),
    COMPANY("Company"),
    LICENCE("Licences"),
    BRANCH("Branch"),
    BOOKS("Books"),
    SETTINGS("Settings"),
    ONBOARDING("Set-up"),
    ITEM("Medicine"),
    MANUFACTURER("Manufacturer"),
    ITEM_CATEGORY("Medicine category"),
    STORAGE_CONDITION("Storage condition"),
    WAREHOUSE("Warehouse"),
    SALT("Salt"),
    COMPOSITION("Composition"),
    BRAND("Brand"),
    SCHEDULE_RULE("Schedule rule"),
    UNIT("Unit"),
    UNIT_CONVERSION("Unit conversion"),
    NUMBER_SERIES("Number series"),
    TAX_RATE("Tax rate"),
    HSN_TAX("HSN rate"),
    GST_RATE_CHANGE("GST rate change"),
    FILE("File"),
    IMPORT_JOB("Data import"),
    BULK_UPDATE_JOB("Bulk update"),
    SUPPLIER("Supplier"),
    CUSTOMER("Customer"),
    CUSTOMER_GROUP("Customer group"),
    CUSTOMER_CREDIT("Customer credit"),
    SUPPLIER_PRICE("Supplier price"),
    RATE_CONTRACT("Rate contract"),
    VOUCHER("Voucher"),
    LEDGER("Ledger"),
    GOODS_RECEIPT("Goods received note"),
    PURCHASE_ORDER("Purchase order"),
    PURCHASE_INVOICE("Purchase invoice"),
    SHORT_BOOK("Short book"),
    SUPPLIER_CLAIM("Supplier claim"),
    PURCHASE_RETURN("Purchase return"),
    SALES_RETURN("Sales return"),
    FREE_QTY_SCHEME("Free-quantity scheme"),
    TRADE_SCHEME("Trade scheme"),

    RACK("Rack"),
    BATCH_CATEGORY("Batch category"),
    STOCK_ADJUSTMENT("Stock adjustment"),
    ITEM_BRANCH_SETTING("Reorder level"),
    BATCH("Batch"),
    STOCK_RECONCILIATION("Stock reconciliation"),
    IMPORT_TEMPLATE_JOB("Import template check"),
    PRESCRIPTION("Prescription record"),
    PRESCRIPTION_ACCESS("Prescription access"),
    PRESCRIPTION_ATTACHMENT("Prescription attachment"),
    PRESCRIPTION_VAULT_POLICY("Prescription legal hold"),
    CUSTOMER_HEALTH("Customer health notes"),

    DEVICE("Device"),
    PRINTER_PROFILE("Printer profile"),
    COUNTER("Counter"),
    PRACTICE_SESSION("Practice session"),
    CALL_REQUEST("Set-up call request"),
    SUPPORT_ACCESS_GRANT("Support access"),
    ALERT_RULE("Alert rule"),
    EMAIL_SETTING("Email notification settings"),
    SALESMAN("Salesman or agent"),
    TRANSPORTER("Transporter"),
    TERMS_CONDITION("Terms and conditions"),
    NARRATION("Narration"),
    PAYMENT_MODE("Payment mode"),
    SALES_ROUTE("Delivery route"),
    CUSTOMER_SALES_SETUP("Customer route and salesman"),
    DOCTOR("Doctor"),
    PHARMACIST("Pharmacist"),
    HELD_BILL("Held bill"),
    BANNED_DRUG("Banned or recalled drug"),
    ITEM_BUNDLE("Bundle or kit"),
    RETURN_INSPECTION("Return inspection"),
    CEILING_PRICE("Ceiling price"),
    SALES_INVOICE("Sales invoice"),
    BANK_ACCOUNT("Bank account"),
    LICENSE("License"),
    SUPPLIER_PAYMENT("Supplier payment"),
    PARTY_ADJUSTMENT("Contra voucher or interest note"),
    LEDGER_ACCOUNT("Ledger account"),
    REPORT("Report");

    private final String label;

    AuditEntity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
