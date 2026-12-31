package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;

/**
 * The document masters (DOC-04) that share one API and one screen: what sales and purchase documents pick from. Each
 * kind has its own table and entity; this says which, the optional fields it carries, how long its name may be
 * and the words used in messages. The list is code, not data: adding a kind needs a table and a migration.
 */
public enum MasterKind {

    SALESMEN("salesmen", Salesman.class, Salesman::new, "SALESMAN", "salesman or agent", AuditEntity.SALESMAN, 100,
            EnumSet.of(Field.CODE, Field.MOBILE, Field.EMAIL, Field.COMMISSION)),
    TRANSPORTERS("transporters", Transporter.class, Transporter::new, "TRANSPORTER", "transporter", AuditEntity.TRANSPORTER, 200,
            EnumSet.of(Field.GSTIN, Field.MOBILE)),
    TERMS("terms-and-conditions", TermsCondition.class, TermsCondition::new, "TERMS", "terms and conditions entry",
            AuditEntity.TERMS_CONDITION, 100, EnumSet.of(Field.BODY)),
    NARRATIONS("narrations", Narration.class, Narration::new, "NARRATION", "narration", AuditEntity.NARRATION, 200,
            EnumSet.noneOf(Field.class)),
    PAYMENT_MODES("payment-modes", PaymentMode.class, PaymentMode::new, "PAYMENT_MODE", "payment mode", AuditEntity.PAYMENT_MODE, 60,
            EnumSet.of(Field.CODE)),
    ROUTES("routes", SalesRoute.class, SalesRoute::new, "ROUTE", "route", AuditEntity.SALES_ROUTE, 100,
            EnumSet.noneOf(Field.class)),
    AGENTS("agents", SalesAgent.class, SalesAgent::new, "AGENT", "agent", AuditEntity.AGENT, 100,
            EnumSet.of(Field.CODE, Field.MOBILE, Field.EMAIL, Field.COMMISSION, Field.GSTIN, Field.PAN));

    /** The optional columns a kind may carry besides its name and active flag. */
    public enum Field {
        CODE, MOBILE, EMAIL, COMMISSION, GSTIN, BODY, PAN
    }

    private interface Maker {

        DocumentMaster make(UUID tenantId, UUID by, Instant now);
    }

    private final String path;
    private final Class<? extends DocumentMaster> type;
    private final Maker maker;
    private final String errorKey;
    private final String noun;
    private final AuditEntity auditEntity;
    private final int nameMax;
    private final Set<Field> fields;

    MasterKind(String path, Class<? extends DocumentMaster> type, Maker maker, String errorKey, String noun, AuditEntity auditEntity,
            int nameMax, Set<Field> fields) {
        this.path = path;
        this.type = type;
        this.maker = maker;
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

    public Class<? extends DocumentMaster> type() {
        return type;
    }

    public DocumentMaster make(UUID tenantId, MasterDetails details, UUID by, Instant now) {
        DocumentMaster made = maker.make(tenantId, by, now);
        made.write(details);
        return made;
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
}
