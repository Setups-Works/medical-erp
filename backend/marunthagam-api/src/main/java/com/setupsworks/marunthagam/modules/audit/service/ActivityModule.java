package com.setupsworks.marunthagam.modules.audit.service;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;

/**
 * The area of the product a kind of record belongs to, so the Activity timeline can be narrowed to "Purchasing" or
 * "Devices" without the reader knowing record names. Grouping is a presentation choice (the builder's, for the BA to
 * confirm); a kind of record not listed here shows under {@link #OTHER}.
 */
public enum ActivityModule {
    PEOPLE("People and access", EnumSet.of(AuditEntity.USER, AuditEntity.ROLE, AuditEntity.PERMISSION,
            AuditEntity.INVITATION)),
    SETUP("Business set-up", EnumSet.of(AuditEntity.BUSINESS, AuditEntity.COMPANY, AuditEntity.LICENCE,
            AuditEntity.BRANCH, AuditEntity.BOOKS, AuditEntity.SETTINGS, AuditEntity.API_KEY, AuditEntity.WEBHOOK, AuditEntity.ONBOARDING, AuditEntity.SUPPORT_TICKET,
            AuditEntity.NUMBER_SERIES, AuditEntity.PRACTICE_SESSION, AuditEntity.CALL_REQUEST, AuditEntity.SUPPORT_ACCESS_GRANT,
            AuditEntity.ALERT_RULE, AuditEntity.PERIOD_LOCK, AuditEntity.EMAIL_SETTING, AuditEntity.SMS_SETTING, AuditEntity.SMS_TEMPLATE, AuditEntity.BANK_ACCOUNT, AuditEntity.LICENSE, AuditEntity.SUBSCRIPTION)),
    TAX("Tax and units", EnumSet.of(AuditEntity.UNIT, AuditEntity.UNIT_CONVERSION, AuditEntity.TAX_RATE, AuditEntity.HSN_TAX,
            AuditEntity.GST_RATE_CHANGE)),
    CATALOGUE("Medicine catalogue", EnumSet.of(AuditEntity.ITEM, AuditEntity.MANUFACTURER,
            AuditEntity.ITEM_CATEGORY, AuditEntity.STORAGE_CONDITION, AuditEntity.SALT, AuditEntity.COMPOSITION,
            AuditEntity.BRAND, AuditEntity.SCHEDULE_RULE)),
    PARTIES("Suppliers and customers", EnumSet.of(AuditEntity.SUPPLIER, AuditEntity.CUSTOMER, AuditEntity.DELIVERY_TRIP, AuditEntity.SCHEME_CLAIM, AuditEntity.TAX_SECTION, AuditEntity.TAX_DEDUCTION, AuditEntity.FIXED_ASSET, AuditEntity.LOAN, AuditEntity.SCHEDULE_X_COPY, AuditEntity.GST_RETURN, AuditEntity.CUSTOMER_OCCASION, AuditEntity.FESTIVAL, AuditEntity.CRM_MESSAGE_SETTING, AuditEntity.FOLLOW_UP, AuditEntity.WHATSAPP_CAMPAIGN, AuditEntity.COMPLAINT, AuditEntity.MEMBERSHIP_PLAN, AuditEntity.MEMBERSHIP, AuditEntity.CUSTOMER_SEGMENT, AuditEntity.LOYALTY_ENTRY, AuditEntity.LOYALTY_PROGRAM, AuditEntity.PARTY_REGISTRATION, AuditEntity.CUSTOMER_GROUP, AuditEntity.PRICE_LIST, AuditEntity.PRICE_RULE, AuditEntity.COMPANY_DISCOUNT, AuditEntity.OFFER, AuditEntity.CUSTOMER_CREDIT,
            AuditEntity.SUPPLIER_PRICE, AuditEntity.RATE_CONTRACT)),
    DOCUMENTS("Document masters", EnumSet.of(AuditEntity.SALESMAN, AuditEntity.AGENT, AuditEntity.TRANSPORTER,
            AuditEntity.TERMS_CONDITION, AuditEntity.NARRATION, AuditEntity.PAYMENT_MODE, AuditEntity.CARD_TERMINAL, AuditEntity.SALES_ROUTE,
            AuditEntity.CUSTOMER_SALES_SETUP)),
    COMPLIANCE("Compliance", EnumSet.of(AuditEntity.DOCTOR, AuditEntity.PHARMACIST, AuditEntity.BANNED_DRUG, AuditEntity.CEILING_PRICE, AuditEntity.RETENTION_POLICY, AuditEntity.DATA_DELETION_REQUEST)),
    SALES("Sales", EnumSet.of(AuditEntity.GIFT_VOUCHER, AuditEntity.SALES_TARGET, AuditEntity.FIELD_VISIT, AuditEntity.SALESMAN_LOGIN, AuditEntity.SUB_STOCKIST, AuditEntity.SUB_STOCKIST_SALE, AuditEntity.SUB_STOCKIST_SETTLEMENT, AuditEntity.HELD_BILL, AuditEntity.DELIVERY_ORDER, AuditEntity.QUOTATION, AuditEntity.CASH_SHIFT, AuditEntity.SALES_INVOICE, AuditEntity.SALES_ORDER, AuditEntity.DELIVERY_CHALLAN, AuditEntity.DISPATCH_CHECK, AuditEntity.RETURN_INSPECTION, AuditEntity.SALES_RETURN, AuditEntity.CUSTOMER_CLAIM, AuditEntity.EWAY_BILL, AuditEntity.REPLACEMENT)),
    PURCHASING("Purchasing", EnumSet.of(AuditEntity.GOODS_RECEIPT, AuditEntity.GRN_CHECK, AuditEntity.PURCHASE_ORDER, AuditEntity.TRADE_CONNECTION, AuditEntity.PORTAL_ACCESS, AuditEntity.TRADE_ITEM_MATCH, AuditEntity.TRADE_ORDER, AuditEntity.STOCK_REQUEST, AuditEntity.APPROVAL, AuditEntity.INDENT, AuditEntity.PURCHASE_INVOICE, AuditEntity.SHORT_BOOK, AuditEntity.SUPPLIER_CLAIM,
            AuditEntity.PURCHASE_RETURN,
            AuditEntity.FREE_QTY_SCHEME, AuditEntity.TRADE_SCHEME)),
    INVENTORY("Inventory", EnumSet.of(AuditEntity.RACK, AuditEntity.STOCK_ADJUSTMENT, AuditEntity.STOCK_DESTRUCTION, AuditEntity.STOCK_TRANSFER, AuditEntity.STOCK_VOUCHER, AuditEntity.STOCK_JOURNAL, AuditEntity.STOCK_COUNT, AuditEntity.STOCK_RESERVATION, AuditEntity.STOCK_LOCATION_MOVE,
            AuditEntity.ITEM_BRANCH_SETTING, AuditEntity.STOCK_RECONCILIATION,
            AuditEntity.BATCH, AuditEntity.BATCH_CATEGORY)),
    DATA("Imports and files", EnumSet.of(AuditEntity.FILE, AuditEntity.IMPORT_JOB, AuditEntity.BULK_UPDATE_JOB,
            AuditEntity.IMPORT_TEMPLATE_JOB)),
    ACCOUNTS("Accounts", EnumSet.of(AuditEntity.VOUCHER, AuditEntity.LEDGER, AuditEntity.POSTING_RULE, AuditEntity.CHEQUE, AuditEntity.RATE_NOTE, AuditEntity.JOURNAL, AuditEntity.COMMISSION_VOUCHER, AuditEntity.FINANCIAL_YEAR, AuditEntity.ADVANCE_TAX, AuditEntity.COLLECTION_SHEET)),
    DEVICES("Devices and counters", EnumSet.of(AuditEntity.DEVICE, AuditEntity.PRINTER_PROFILE,
            AuditEntity.COUNTER)),
    OTHER("Other", EnumSet.noneOf(AuditEntity.class));

    private final String label;
    private final Set<AuditEntity> entities;

    ActivityModule(String label, Set<AuditEntity> entities) {
        this.label = label;
        this.entities = entities;
    }

    public String label() {
        return label;
    }

    /** The stored names of the kinds of record in this area; for {@link #OTHER}, everything no area claims. */
    List<String> entityNames() {
        return entities.stream().map(Enum::name).sorted().toList();
    }

    /** Names claimed by some area, used to find what {@link #OTHER} means. */
    static List<String> claimedNames() {
        return Arrays.stream(values()).filter(m -> m != OTHER).flatMap(m -> m.entityNames().stream()).toList();
    }

    static ActivityModule of(String entityName) {
        return Arrays.stream(values()).filter(m -> m.entityNames().contains(entityName)).findFirst().orElse(OTHER);
    }

    static Optional<ActivityModule> byName(String name) {
        return Arrays.stream(values()).filter(m -> m.name().equals(name)).findFirst();
    }
}
