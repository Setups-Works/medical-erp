package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.sales.repository.PrintDesignStore;
import com.setupsworks.marunthagam.modules.sales.repository.PrintDesignStore.Design;
import com.setupsworks.marunthagam.modules.sales.repository.PrintDesignStore.Field;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Print designer (/admin/printing/designer, DOC-05): per document type, the fields a printed document shows, its logo, its own terms and the copies a print makes with what each says. Nothing saved means every
 * default field on, the Settings terms and one copy "Original". The bill reprint page reads the effective design ({@link #effective}) and draws the bill from it. Needs sales.printdesign.manage to change; seeing it
 * needs .view (the logo is also served to people who may print). Choosable fields and document types are reference data.
 */
@Service
public class PrintDesignService {

    public static final String VIEW = "sales.printdesign.view";
    public static final String MANAGE = "sales.printdesign.manage";
    private static final TypeReference<List<String>> LIST = new TypeReference<>() { };

    @Schema(name = "PrintDesignField")
    public record FieldOption(String code, String label, boolean defaultOn) {
    }

    @Schema(name = "PrintDesignDocType")
    public record DocTypeOption(String code, String label, List<FieldOption> fields) {
    }

    @Schema(name = "PrintDesignOptions")
    public record Options(List<DocTypeOption> docTypes, int maxCopies, int maxLabel, int maxTerms, long maxLogoBytes, boolean canManage) {
    }

    /** {@code saved} false means these are the defaults. {@code version} is null until saved. */
    @Schema(name = "PrintDesign")
    public record View(String docType, List<String> fields, String terms, int copies, List<String> copyLabels, boolean hasLogo, boolean saved, Long version, Instant updatedAt) {
    }

    @Schema(name = "SavePrintDesignRequest")
    public record SaveRequest(List<String> fields, String terms, Integer copies, List<String> copyLabels) {
    }

    public record Logo(String contentType, byte[] bytes) {
    }

    private final PrintDesignStore store;
    private final PrintDesignProperties properties;
    private final PermissionChecker permissions;
    private final FileStore files;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    PrintDesignService(PrintDesignStore store, PrintDesignProperties properties, PermissionChecker permissions, FileStore files, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.files = files;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        List<Field> all = store.fields(null);
        List<DocTypeOption> types = store.docTypes().stream().map(t -> new DocTypeOption(t.code(), t.label(),
                all.stream().filter(f -> f.docType().equals(t.code())).map(f -> new FieldOption(f.code(), f.label(), f.defaultOn())).toList())).toList();
        return new Options(types, properties.maxCopies(), properties.maxLabel(), properties.maxTerms(), properties.maxLogoBytes(), permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public View get(String docType) {
        permissions.require(VIEW);
        return effective(docType);
    }

    /** What a print of this document type must follow: the saved design, or the defaults. Used by the print view (needs no design permission: printing is allowed to read it). */
    @Transactional(readOnly = true)
    public View effective(String docType) {
        checkType(docType);
        UUID tenantId = TenantContext.requireTenantId();
        var saved = store.find(tenantId, docType);
        if (saved.isPresent()) {
            Design d = saved.get();
            return new View(docType, read(d.fields()), d.terms(), d.copies(), read(d.copyLabels()), d.logoFileId() != null, true, d.version(), d.updatedAt());
        }
        return new View(docType, store.fields(docType).stream().filter(Field::defaultOn).map(Field::code).toList(), null, 1, List.of(properties.defaultLabel()), false, false, null, null);
    }

    @Transactional
    public View save(String docType, Long version, SaveRequest r) {
        permissions.require(MANAGE);
        checkType(docType);
        UUID tenantId = TenantContext.requireTenantId();
        List<String> fields = checkedFields(docType, r == null ? null : r.fields());
        String terms = r.terms() == null || r.terms().isBlank() ? null : r.terms().trim();
        if (terms != null && terms.length() > properties.maxTerms()) {
            throw bad("terms", "Use at most " + properties.maxTerms() + " characters.");
        }
        int copies = r.copies() == null ? 1 : r.copies();
        if (copies < 1 || copies > properties.maxCopies()) {
            throw bad("copies", "Choose 1 to " + properties.maxCopies() + " copies.");
        }
        List<String> labels = new ArrayList<>();
        List<String> given = r.copyLabels() == null ? List.of() : r.copyLabels();
        for (int i = 0; i < copies; i++) {
            String l = i < given.size() && given.get(i) != null ? given.get(i).trim() : "";
            if (l.isEmpty() || l.length() > properties.maxLabel()) {
                throw bad("copyLabels", "Name each copy in 1 to " + properties.maxLabel() + " characters.");
            }
            labels.add(l);
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        var existing = store.find(tenantId, docType);
        if (existing.isEmpty()) {
            store.insert(tenantId, Uuids.v7(), docType, json.writeValueAsString(fields), terms, copies, json.writeValueAsString(labels), by, now);
        } else {
            if (version == null || !store.update(tenantId, docType, version, json.writeValueAsString(fields), terms, copies, json.writeValueAsString(labels), now, by)) {
                throw conflict();
            }
        }
        audit.record(AuditEvent.of(existing.isPresent() ? AuditAction.UPDATE : AuditAction.CREATE, AuditEntity.PRINT_DESIGN, docType, "Saved the print design of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' '))
                .after(Map.of("fields", fields, "copies", copies, "copyLabels", labels, "ownTerms", terms != null)));
        return effective(docType);
    }

    @Transactional
    public View reset(String docType) {
        permissions.require(MANAGE);
        checkType(docType);
        if (store.delete(TenantContext.requireTenantId(), docType)) {
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.PRINT_DESIGN, docType, "Went back to the standard print design of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' ')));
        }
        return effective(docType);
    }

    @Transactional
    public View uploadLogo(String docType, String name, byte[] bytes) {
        permissions.require(MANAGE);
        checkType(docType);
        UUID tenantId = TenantContext.requireTenantId();
        if (store.find(tenantId, docType).isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRINT_DESIGN_NOT_SAVED", "Save the design first, then add the logo.");
        }
        var info = files.put("PRINT_LOGO", name == null || name.isBlank() ? "logo" : name, bytes, Set.of(FileKind.PNG, FileKind.JPEG), properties.maxLogoBytes());
        store.setLogo(tenantId, docType, info.id(), clock.instant(), TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRINT_DESIGN, docType, "Changed the logo of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' ')));
        return effective(docType);
    }

    @Transactional
    public View removeLogo(String docType) {
        permissions.require(MANAGE);
        checkType(docType);
        UUID tenantId = TenantContext.requireTenantId();
        if (store.setLogo(tenantId, docType, null, clock.instant(), TenantContext.userId().orElse(null))) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRINT_DESIGN, docType, "Removed the logo of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' ')));
        }
        return effective(docType);
    }

    /** The logo image, for anyone who may see the design or print documents. */
    @Transactional(readOnly = true)
    public Logo logo(String docType) {
        if (!permissions.has(VIEW) && !permissions.has(SalesInvoicePrintService.PRINT)) {
            permissions.require(VIEW);
        }
        checkType(docType);
        UUID fileId = store.find(TenantContext.requireTenantId(), docType).map(Design::logoFileId).orElse(null);
        StoredFileContent file = fileId == null ? null : files.get(fileId).orElse(null);
        if (file == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRINT_LOGO_NOT_FOUND", "There is no logo.");
        }
        return new Logo(file.info().kind().contentType(), file.bytes());
    }

    // ---------------------------------------------------------------- helpers

    private void checkType(String docType) {
        if (docType == null || store.docTypes().stream().noneMatch(t -> t.code().equals(docType))) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRINT_DOCUMENT_TYPE_NOT_FOUND", "We couldn’t find that document type.");
        }
    }

    private List<String> checkedFields(String docType, List<String> given) {
        if (given == null) {
            throw bad("fields", "Choose the fields to show.");
        }
        Set<String> allowed = new LinkedHashSet<>(store.fields(docType).stream().map(Field::code).toList());
        Set<String> chosen = new LinkedHashSet<>();
        for (String f : given) {
            if (f == null || !allowed.contains(f)) {
                throw bad("fields", "Choose the fields from the list.");
            }
            chosen.add(f);
        }
        // Keep the order of the reference list, so the same choice always saves the same way.
        return allowed.stream().filter(chosen::contains).toList();
    }

    private List<String> read(String text) {
        return json.readValue(text, LIST);
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "PRINT_DESIGN_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
