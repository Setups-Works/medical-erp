package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.DocumentMaster;
import com.setupsworks.marunthagam.modules.sales.domain.MasterDetails;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind.Field;
import com.setupsworks.marunthagam.modules.sales.dto.request.DocumentMasterUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.NewDocumentMasterRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DocumentMasterPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DocumentMasterResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.DocumentMasterMapper;
import com.setupsworks.marunthagam.modules.sales.repository.DocumentMasterRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.persistence.PersistenceException;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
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

    private static final Pattern CODE = Pattern.compile("^[A-Z0-9]{1,10}$");
    private static final Pattern MOBILE = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+$");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern PAN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int BODY_MAX = 2000;

    private final DocumentMasterRepository masters;
    private final DocumentMasterMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    DocumentMasterService(DocumentMasterRepository masters, DocumentMasterMapper mapper, AuditRecorder audit, Clock clock) {
        this.masters = masters;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** The whole set of values as the client sent them. */
    private record MasterChange(String code, String name, String mobile, String email, String commissionPercent,
            String gstin, String body, boolean active, String pan) {
    }

    /** {@code path}: the list's name in the URL (salesmen, transporters...). */
    @Transactional(readOnly = true)
    public DocumentMasterPageResponse list(String path, String q, Boolean active, int page, int size) {
        String term = q == null || q.isBlank() ? null : tidy(q);
        Page<DocumentMaster> found = masters.find(kind(path), TenantContext.requireTenantId(), term, active,
                Paging.at(page, size));
        return new DocumentMasterPageResponse(found.map(mapper::toResponse).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public DocumentMasterResponse create(String path, NewDocumentMasterRequest r) {
        MasterKind kind = kind(path);
        UUID tenantId = TenantContext.requireTenantId();
        MasterDetails d = details(kind, new MasterChange(r.code(), r.name(), r.mobile(), r.email(),
                r.commissionPercent(), r.gstin(), r.body(), true, r.pan()));
        checkFree(kind, tenantId, d, null);
        DocumentMaster made = kind.make(tenantId, d, TenantContext.userId().orElse(null), clock.instant());
        save(kind, made);
        audit.record(AuditEvent.of(AuditAction.CREATE, kind.auditEntity(), made.getId(),
                "Added " + kind.noun() + " " + d.name()).after(auditValues(d)));
        return mapper.toResponse(made);
    }

    @Transactional
    public DocumentMasterResponse update(String path, UUID id, DocumentMasterUpdateRequest r, long version) {
        MasterKind kind = kind(path);
        UUID tenantId = TenantContext.requireTenantId();
        DocumentMaster current = masters.findForUpdate(kind, tenantId, id).orElseThrow(() -> notFound(kind));
        if (current.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        MasterDetails next = details(kind, new MasterChange(r.code(), r.name(), r.mobile(), r.email(),
                r.commissionPercent(), r.gstin(), r.body(), r.active(), r.pan()));
        Map<String, Object> before = auditValues(current.details());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return mapper.toResponse(current); // nothing changed: no new version, no audit entry
        }
        checkFree(kind, tenantId, next, id);
        current.change(next, TenantContext.userId().orElse(null), clock.instant());
        save(kind, current);
        audit.record(AuditEvent.of(AuditAction.UPDATE, kind.auditEntity(), id,
                "Changed " + kind.noun() + " " + next.name()).before(before).after(after));
        return mapper.toResponse(current);
    }

    private static MasterKind kind(String path) {
        return MasterKind.fromPath(path).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "SALES_MASTER_KIND_UNKNOWN", "This list doesn't exist."));
    }

    /** Another save can take the code or name after the check: the unique index that fired decides the message. */
    private void save(MasterKind kind, DocumentMaster master) {
        try {
            masters.save(master);
        } catch (PersistenceException | DataIntegrityViolationException e) {
            String cause = String.valueOf(NestedExceptionUtils.getMostSpecificCause(e).getMessage());
            if (!cause.contains("duplicate key")) {
                throw e;
            }
            throw cause.contains("_code") ? codeTaken(kind) : nameTaken(kind);
        }
    }

    // ---------------------------------------------------------------- rules

    /** Tidies and checks every field this kind carries; the ones it doesn't are dropped. */
    private static MasterDetails details(MasterKind kind, MasterChange c) {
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
        return new MasterDetails(code, name, mobile, email, commission, gstin, body, c.active(), pan);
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

    private void checkFree(MasterKind kind, UUID tenantId, MasterDetails v, UUID exceptId) {
        if (kind.has(Field.CODE) && masters.codeTaken(kind, tenantId, v.code(), exceptId)) {
            throw codeTaken(kind);
        }
        if (masters.nameTaken(kind, tenantId, v.name(), exceptId)) {
            throw nameTaken(kind);
        }
    }

    // ---------------------------------------------------------------- views

    private static Map<String, Object> auditValues(MasterDetails v) {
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

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }

    private static MarunthagamException notFound(MasterKind kind) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_" + kind.errorKey() + "_NOT_FOUND",
                "This " + kind.noun() + " doesn't exist.");
    }

    private static MarunthagamException codeTaken(MasterKind kind) {
        return new MarunthagamException(ErrorKind.CONFLICT, "SALES_" + kind.errorKey() + "_CODE_TAKEN",
                "Another " + kind.noun() + " already has this code.");
    }

    private static MarunthagamException nameTaken(MasterKind kind) {
        return new MarunthagamException(ErrorKind.CONFLICT, "SALES_" + kind.errorKey() + "_NAME_TAKEN",
                "A " + kind.noun() + " with this " + (kind == MasterKind.TERMS ? "title" : kind == MasterKind.NARRATIONS
                        ? "text" : "name") + " already exists.");
    }
}
