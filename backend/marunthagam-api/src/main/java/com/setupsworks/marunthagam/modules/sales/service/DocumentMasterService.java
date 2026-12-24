package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind.Field;
import com.setupsworks.marunthagam.modules.sales.repository.DocumentMasterStore;
import com.setupsworks.marunthagam.modules.sales.repository.DocumentMasterStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The document masters (/masters/salesmen, DOC-04): salesmen and agents, transporters, terms and conditions,
 * narrations and payment modes. Read needs {@code sales.master.view}, change needs {@code sales.master.manage}.
 * Rules (builder's, Prakalya to confirm): never deleted, only made inactive; the name (title, text) is unique per
 * business ignoring case and extra spaces; a salesman or payment mode has a code, upper-case and unique per business;
 * a mobile is stored as +91 and ten digits; a salesman's commission is 0 to 100 with up to 2 decimals (empty = not set);
 * a transporter's GSTIN is optional and follows the GSTIN rule. Fields a kind doesn't carry are ignored. Audited;
 * changes are optimistic (If-Match = version); a save that changes nothing keeps the version and writes no audit entry.
 */
@Service
public class DocumentMasterService {

    public static final String VIEW = "sales.master.view";
    public static final String MANAGE = "sales.master.manage";

    private static final Pattern CODE = Pattern.compile("^[A-Z0-9]{1,10}$");
    private static final Pattern MOBILE = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+$");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern PAN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int BODY_MAX = 2000;

    private final DocumentMasterStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    DocumentMasterService(DocumentMasterStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** One master as the API returns it; fields the kind doesn't carry are null. The commission is exact text. */
    public record DocumentMaster(UUID id, String code, String name, String mobile, String email,
            String commissionPercent, String gstin, String body, boolean active, Instant updatedAt, long version,
            String pan) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record DocumentMasterPage(List<DocumentMaster> items, int page, int size, long totalItems, int totalPages) {
    }

    /** The whole set of values (create and PUT) as the client sent them; the service tidies and checks them. */
    public record MasterChange(String code, String name, String mobile, String email, String commissionPercent,
            String gstin, String body, boolean active, long version, String pan) {
    }

    @Transactional(readOnly = true)
    public DocumentMasterPage list(MasterKind kind, String q, Boolean active, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : tidy(q);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        DocumentMasterStore.Page rows = store.page(kind, tenantId, term, active,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new DocumentMasterPage(rows.rows().stream().map(DocumentMasterService::view).toList(), page, size,
                rows.total(), totalPages);
    }

    @Transactional
    public DocumentMaster create(MasterKind kind, MasterChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = values(kind, c);
        checkFree(kind, tenantId, v, null);
        UUID id;
        try {
            id = store.insert(kind, tenantId, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(kind, e); // another save took the code or name between the check and the insert
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, kind.auditEntity(), id, "Added " + kind.noun() + " " + v.name())
                .after(auditValues(v)));
        return view(store.find(kind, tenantId, id, false).orElseThrow(() -> notFound(kind)));
    }

    @Transactional
    public DocumentMaster update(MasterKind kind, UUID id, MasterChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        DocumentMasterStore.Row current = store.find(kind, tenantId, id, true).orElseThrow(() -> notFound(kind));
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values next = values(kind, c);
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        checkFree(kind, tenantId, next, id);
        try {
            store.update(kind, tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(kind, e);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, kind.auditEntity(), id,
                "Changed " + kind.noun() + " " + next.name()).before(before).after(after));
        return view(store.find(kind, tenantId, id, false).orElseThrow(() -> notFound(kind)));
    }

    // ---------------------------------------------------------------- rules

    /** Tidies and checks every field this kind carries; the ones it doesn't are dropped. */
    static Values values(MasterKind kind, MasterChange c) {
        String name = c.name() == null ? "" : tidy(c.name());
        if (name.isEmpty()) {
            throw bad("SALES_MASTER_NAME_REQUIRED", "Enter " + nameLabel(kind) + ".");
        }
        if (name.length() > kind.nameMax() || CONTROL.matcher(name).find()) {
            throw bad("SALES_MASTER_NAME_INVALID", "Keep it under " + kind.nameMax() + " characters, with no special characters.");
        }
        String code = null;
        if (kind.has(Field.CODE)) {
            code = c.code() == null ? "" : c.code().trim().toUpperCase(Locale.ROOT);
            if (code.isEmpty()) {
                throw bad("SALES_MASTER_CODE_REQUIRED", "Enter a code.");
            }
            if (!CODE.matcher(code).matches()) {
                throw bad("SALES_MASTER_CODE_INVALID", "Use 1 to 10 letters or digits.");
            }
        }
        String mobile = kind.has(Field.MOBILE) ? mobile(c.mobile()) : null;
        String email = kind.has(Field.EMAIL) ? email(c.email()) : null;
        BigDecimal commission = kind.has(Field.COMMISSION) ? commission(c.commissionPercent()) : null;
        String gstin = kind.has(Field.GSTIN) ? gstin(c.gstin()) : null;
        String body = kind.has(Field.BODY) ? body(c.body()) : null;
        String pan = kind.has(Field.PAN) ? pan(c.pan(), gstin) : null;
        return new Values(code, name, mobile, email, commission, gstin, body, c.active(), pan);
    }

    private static String nameLabel(MasterKind kind) {
        return switch (kind) {
            case TERMS -> "a title";
            case NARRATIONS -> "the narration";
            default -> "a name";
        };
    }

    /** Name trimmed with runs of spaces collapsed: what is stored and compared. */
    static String tidy(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    /** +91 and ten digits, from what was typed: spaces, hyphens, a leading +91 or 0 are dropped. Blank = none. */
    private static String mobile(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String digits = raw.replaceAll("[\\s-]", "").replaceFirst("^(\\+91|0)", "");
        if (!MOBILE.matcher(digits).matches()) {
            throw bad("SALES_MASTER_MOBILE_INVALID", "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.");
        }
        return "+91" + digits;
    }

    private static String email(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String e = raw.trim().toLowerCase(Locale.ROOT);
        if (e.length() > 254 || !EMAIL.matcher(e).matches()) {
            throw bad("SALES_MASTER_EMAIL_INVALID", "Enter a valid email address.");
        }
        return e;
    }

    private static BigDecimal commission(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String t = raw.trim();
        if (!PERCENT.matcher(t).matches() || new BigDecimal(t).compareTo(BigDecimal.valueOf(100)) > 0) {
            throw bad("SALES_MASTER_COMMISSION_INVALID", "Enter a percent from 0 to 100, with up to 2 decimals.");
        }
        return new BigDecimal(t).setScale(2);
    }

    /** GSTIN_FETCH.md §4 steps 1, 3 and 4 (format, PAN, check character). */
    private static String gstin(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String g = raw.trim().toUpperCase(Locale.ROOT);
        if (!Gstin.hasValidFormat(g)) {
            throw bad("SALES_MASTER_GSTIN_INVALID", "Enter the 15-character GSTIN, for example 33AAJCN0778N1ZZ.");
        }
        if (!Gstin.hasValidPan(g)) {
            throw bad("SALES_MASTER_GSTIN_INVALID", "Characters 3–12 of a GSTIN must be a PAN.");
        }
        if (!Gstin.hasValidCheckCharacter(g)) {
            throw bad("SALES_MASTER_GSTIN_INVALID", "This GSTIN has a typing mistake: the last character doesn't match.");
        }
        return g;
    }

    /** Income-tax PAN; when a GSTIN is given too, its characters 3 to 12 are the same PAN. */
    private static String pan(String raw, String gstin) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String p = raw.trim().toUpperCase(Locale.ROOT);
        if (!PAN.matcher(p).matches()) {
            throw bad("SALES_MASTER_PAN_INVALID", "Enter the 10-character PAN, for example AAJCN0778N.");
        }
        if (gstin != null && !gstin.substring(2, 12).equals(p)) {
            throw bad("SALES_MASTER_PAN_INVALID", "The PAN doesn't match the one inside the GSTIN.");
        }
        return p;
    }

    private static String body(String raw) {
        String b = raw == null ? "" : raw.trim().replace("\r\n", "\n");
        if (b.isEmpty()) {
            throw bad("SALES_MASTER_BODY_REQUIRED", "Enter the terms.");
        }
        if (b.length() > BODY_MAX) {
            throw bad("SALES_MASTER_BODY_INVALID", "Keep it under " + BODY_MAX + " characters.");
        }
        return b;
    }

    private void checkFree(MasterKind kind, UUID tenantId, Values v, UUID exceptId) {
        if (kind.has(Field.CODE) && store.codeTaken(kind, tenantId, v.code(), exceptId)) {
            throw codeTaken(kind);
        }
        if (store.nameTaken(kind, tenantId, v.name(), exceptId)) {
            throw nameTaken(kind);
        }
    }

    /** The unique index that fired decides the message: the code or the name. */
    private static MarunthagamException duplicate(MasterKind kind, DuplicateKeyException e) {
        return String.valueOf(e.getMessage()).contains("_code") ? codeTaken(kind) : nameTaken(kind);
    }

    // ---------------------------------------------------------------- views

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, "code", v.code());
        m.put("name", v.name());
        put(m, "mobile", v.mobile());
        put(m, "email", v.email());
        put(m, "commissionPercent", v.commissionPercent() == null ? null : v.commissionPercent().toPlainString());
        put(m, "gstin", v.gstin());
        put(m, "body", v.body());
        put(m, "pan", v.pan());
        m.put("active", v.active());
        return m;
    }

    private static void put(Map<String, Object> m, String key, Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }

    private static DocumentMaster view(DocumentMasterStore.Row r) {
        Values v = r.values();
        return new DocumentMaster(r.id(), v.code(), v.name(), v.mobile(), v.email(),
                v.commissionPercent() == null ? null : v.commissionPercent().toPlainString(), v.gstin(), v.body(),
                v.active(), r.updatedAt(), r.version(), v.pan());
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static MarunthagamException notFound(MasterKind kind) {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_" + kind.errorKey() + "_NOT_FOUND",
                "This " + kind.noun() + " doesn't exist.");
    }

    private static MarunthagamException codeTaken(MasterKind kind) {
        return new MarunthagamException(HttpStatus.CONFLICT, "SALES_" + kind.errorKey() + "_CODE_TAKEN",
                "Another " + kind.noun() + " already has this code.");
    }

    private static MarunthagamException nameTaken(MasterKind kind) {
        return new MarunthagamException(HttpStatus.CONFLICT, "SALES_" + kind.errorKey() + "_NAME_TAKEN",
                "A " + kind.noun() + " with this " + (kind == MasterKind.TERMS ? "title" : kind == MasterKind.NARRATIONS
                        ? "text" : "name") + " already exists.");
    }
}
