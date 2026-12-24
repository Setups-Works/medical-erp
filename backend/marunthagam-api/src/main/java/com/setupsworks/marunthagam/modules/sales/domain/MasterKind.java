package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;

/**
 * The document masters (DOC-04) that share one API and one screen: what sales and purchase documents pick from. Each
 * kind has its own table; this says which table and columns, which optional fields it carries, how long its name may be
 * and the words used in messages. The list is code, not data: adding a kind needs a table and a migration.
 */
public enum MasterKind {

    SALESMEN("salesmen", "salesman", "name", "SALESMAN", "salesman or agent", AuditEntity.SALESMAN, 100,
            EnumSet.of(Field.CODE, Field.MOBILE, Field.EMAIL, Field.COMMISSION)),
    TRANSPORTERS("transporters", "transporter", "name", "TRANSPORTER", "transporter", AuditEntity.TRANSPORTER, 200,
            EnumSet.of(Field.GSTIN, Field.MOBILE)),
    TERMS("terms-and-conditions", "terms_condition", "title", "TERMS", "terms and conditions entry",
            AuditEntity.TERMS_CONDITION, 100, EnumSet.of(Field.BODY)),
    NARRATIONS("narrations", "narration", "text", "NARRATION", "narration", AuditEntity.NARRATION, 200,
            EnumSet.noneOf(Field.class)),
    PAYMENT_MODES("payment-modes", "payment_mode", "name", "PAYMENT_MODE", "payment mode", AuditEntity.PAYMENT_MODE, 60,
            EnumSet.of(Field.CODE)),
    ROUTES("routes", "sales_route", "name", "ROUTE", "route", AuditEntity.SALES_ROUTE, 100,
            EnumSet.noneOf(Field.class)),
    AGENTS("agents", "agent", "name", "AGENT", "agent", AuditEntity.AGENT, 100,
            EnumSet.of(Field.CODE, Field.MOBILE, Field.EMAIL, Field.COMMISSION, Field.GSTIN, Field.PAN));

    /** The optional columns a kind may carry besides its name and active flag. */
    public enum Field {
        CODE, MOBILE, EMAIL, COMMISSION, GSTIN, BODY, PAN
    }

    private final String path;
    private final String table;
    private final String nameColumn;
    private final String errorKey;
    private final String noun;
    private final AuditEntity auditEntity;
    private final int nameMax;
    private final Set<Field> fields;

    MasterKind(String path, String table, String nameColumn, String errorKey, String noun, AuditEntity auditEntity,
            int nameMax, Set<Field> fields) {
        this.path = path;
        this.table = table;
        this.nameColumn = nameColumn;
        this.errorKey = errorKey;
        this.noun = noun;
        this.auditEntity = auditEntity;
        this.nameMax = nameMax;
        this.fields = fields;
    }

    /** The kind for a URL segment ({@code salesmen}, {@code payment-modes}...); empty for anything else. */
    public static Optional<MasterKind> fromPath(String path) {
        return Arrays.stream(values()).filter(k -> k.path.equals(path)).findFirst();
    }

    public String path() {
        return path;
    }

    /** Table name; a constant of this enum, never user input, so it is safe to put in SQL. */
    public String table() {
        return table;
    }

    /** The column holding the name (a title or the text for terms and narrations). */
    public String nameColumn() {
        return nameColumn;
    }

    /** Part of the error codes: {@code SALES_<key>_NOT_FOUND}, {@code _CODE_TAKEN}, {@code _NAME_TAKEN}. */
    public String errorKey() {
        return errorKey;
    }

    /** What it is called in a sentence: "salesman or agent", "payment mode". */
    public String noun() {
        return noun;
    }

    public AuditEntity auditEntity() {
        return auditEntity;
    }

    public int nameMax() {
        return nameMax;
    }

    public boolean has(Field field) {
        return fields.contains(field);
    }

    /** The optional fields of this kind in a stable order. */
    public java.util.List<Field> fieldList() {
        return fields.stream().sorted().toList();
    }
}
