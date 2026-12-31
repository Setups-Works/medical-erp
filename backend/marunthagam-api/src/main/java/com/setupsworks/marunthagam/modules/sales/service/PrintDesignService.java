package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.sales.domain.PrintDesign;
import com.setupsworks.marunthagam.modules.sales.domain.PrintField;
import com.setupsworks.marunthagam.modules.sales.dto.request.SavePrintDesignRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PrintDesignOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PrintDesignResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PrintDocumentTypeResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.PrintDesignMapper;
import com.setupsworks.marunthagam.modules.sales.repository.PrintDesignRepository;
import com.setupsworks.marunthagam.modules.sales.repository.PrintReferenceRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Print designer (/admin/printing/designer, DOC-05): per document type, the fields a printed document shows, its logo, its own terms and the copies a print makes with what each says. Nothing saved means every
 * default field on, the Settings terms and one copy "Original". The bill reprint page reads the effective design ({@link #effective}) and draws the bill from it. The controller asks for the permission; the
 * needs .view (the logo is also served to people who may print). Choosable fields and document types are reference data.
 */
@Service
public class PrintDesignService {

    public static final String VIEW = "sales.printdesign.view";
    public static final String MANAGE = "sales.printdesign.manage";

    public record Logo(String contentType, byte[] bytes) {
    }

    private final PrintDesignRepository designs;
    private final PrintReferenceRepository reference;
    private final PrintDesignMapper mapper;
    private final PrintDesignProperties properties;
    private final PermissionChecker permissions;
    private final FileStore files;
    private final AuditRecorder audit;
    private final Clock clock;

    PrintDesignService(PrintDesignRepository designs, PrintReferenceRepository reference, PrintDesignMapper mapper,
            PrintDesignProperties properties, PermissionChecker permissions, FileStore files, AuditRecorder audit, Clock clock) {
        this.designs = designs;
        this.reference = reference;
        this.mapper = mapper;
        this.properties = properties;
        this.permissions = permissions;
        this.files = files;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PrintDesignOptionsResponse options() {
        List<PrintField> all = reference.findFields();
        List<PrintDocumentTypeResponse> types = reference.findDocTypes().stream().map(t -> new PrintDocumentTypeResponse(t.getCode(), t.getLabel(),
                all.stream().filter(f -> f.getDocType().equals(t.getCode())).map(mapper::toField).toList())).toList();
        return new PrintDesignOptionsResponse(types, properties.maxCopies(), properties.maxLabel(), properties.maxTerms(), properties.maxLogoBytes(), permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public PrintDesignResponse get(String docType) {
        return effective(docType);
    }

    /** What a print of this document type must follow: the saved design, or the defaults. Used by the print view (needs no design permission: printing is allowed to read it). */
    @Transactional(readOnly = true)
    public PrintDesignResponse effective(String docType) {
        checkType(docType);
        return designs.findByTenantIdAndDocType(TenantContext.requireTenantId(), docType).map(mapper::toResponse)
                .orElseGet(() -> new PrintDesignResponse(docType, reference.findFields(docType).stream().filter(PrintField::isDefaultOn)
                        .map(PrintField::getCode).toList(), null, 1, List.of(properties.defaultLabel()), false, false, null, null));
    }

    @Transactional
    public PrintDesignResponse save(String docType, Long version, SavePrintDesignRequest r) {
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
        PrintDesign existing = designs.findForUpdate(tenantId, docType).orElse(null);
        if (existing != null && (version == null || version != existing.getVersion())) {
            throw conflict();
        }
        PrintDesign design = existing == null ? new PrintDesign(tenantId, docType, by, now) : existing;
        design.change(fields, terms, labels, by, now);
        if (existing == null) {
            designs.save(design);
        }
        designs.flush();
        audit.record(AuditEvent.of(existing != null ? AuditAction.UPDATE : AuditAction.CREATE, AuditEntity.PRINT_DESIGN, docType, "Saved the print design of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' '))
                .after(Map.of("fields", fields, "copies", copies, "copyLabels", labels, "ownTerms", terms != null)));
        return effective(docType);
    }

    @Transactional
    public PrintDesignResponse reset(String docType) {
        checkType(docType);
        PrintDesign saved = designs.findForUpdate(TenantContext.requireTenantId(), docType).orElse(null);
        if (saved != null) {
            designs.delete(saved);
            designs.flush();
            audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.PRINT_DESIGN, docType, "Went back to the standard print design of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' ')));
        }
        return effective(docType);
    }

    @Transactional
    public PrintDesignResponse uploadLogo(String docType, String name, byte[] bytes) {
        checkType(docType);
        UUID tenantId = TenantContext.requireTenantId();
        PrintDesign design = designs.findForUpdate(tenantId, docType).orElseThrow(() -> new MarunthagamException(ErrorKind.CONFLICT,
                "PRINT_DESIGN_NOT_SAVED", "Save the design first, then add the logo."));
        var info = files.put("PRINT_LOGO", name == null || name.isBlank() ? "logo" : name, bytes, Set.of(FileKind.PNG, FileKind.JPEG), properties.maxLogoBytes());
        design.changeLogo(info.id(), TenantContext.userId().orElse(null), clock.instant());
        designs.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRINT_DESIGN, docType, "Changed the logo of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' ')));
        return effective(docType);
    }

    @Transactional
    public PrintDesignResponse removeLogo(String docType) {
        checkType(docType);
        PrintDesign design = designs.findForUpdate(TenantContext.requireTenantId(), docType).orElse(null);
        if (design != null) {
            design.changeLogo(null, TenantContext.userId().orElse(null), clock.instant());
            designs.flush();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRINT_DESIGN, docType, "Removed the logo of " + docType.toLowerCase(java.util.Locale.ROOT).replace('_', ' ')));
        }
        return effective(docType);
    }

    /** The logo image, for anyone who may see the design or print documents. */
    @Transactional(readOnly = true)
    public Logo logo(String docType) {
        checkType(docType);
        UUID fileId = designs.findByTenantIdAndDocType(TenantContext.requireTenantId(), docType).map(PrintDesign::getLogoFileId).orElse(null);
        StoredFileContent file = fileId == null ? null : files.get(fileId).orElse(null);
        if (file == null) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "PRINT_LOGO_NOT_FOUND", "There is no logo.");
        }
        return new Logo(file.info().kind().contentType(), file.bytes());
    }

    // ---------------------------------------------------------------- helpers

    private void checkType(String docType) {
        if (docType == null || !reference.existsByCode(docType)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "PRINT_DOCUMENT_TYPE_NOT_FOUND", "We couldn’t find that document type.");
        }
    }

    private List<String> checkedFields(String docType, List<String> given) {
        if (given == null) {
            throw bad("fields", "Choose the fields to show.");
        }
        Set<String> allowed = new LinkedHashSet<>(reference.findFields(docType).stream().map(PrintField::getCode).toList());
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

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(ErrorKind.INVALID, "PRINT_DESIGN_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
