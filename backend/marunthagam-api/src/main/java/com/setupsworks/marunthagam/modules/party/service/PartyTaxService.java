package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.party.api.PartyTaxFacts;
import com.setupsworks.marunthagam.modules.party.repository.PartyTaxStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyTaxStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Income-tax and MSME details of a supplier or customer (PTY-22, PTY-23). PAN must be the characters 3 to 12 of the
 * GSTIN when both are known; a TDS section goes with "tax is deducted" and nothing else; the Udyam number and the
 * agreed payment days belong to a micro, small or medium supplier (agreed days to micro or small only, up to the
 * tenant's limit). The party's version guards a change; a merged party can't be changed; audited, changed fields only.
 */
@Service
public class PartyTaxService implements PartyTaxFacts {

    public static final String MANAGE = "party.tax.manage";
    static final String SECTIONS = "tds_section";
    static final String CATEGORIES = "msme_category";
    static final String MAX_DAYS = "party.msme_max_days";
    private static final Pattern PAN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern UDYAM = Pattern.compile("^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$");

    private final PartyTaxStore store;
    private final FileStore files;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyTaxService(PartyTaxStore store, FileStore files, LookupLists lookups, SettingsFacade settings, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.files = files;
        this.lookups = lookups;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the person typed. Blank text means "none". */
    public record TaxInput(String pan, boolean relatedParty, boolean tdsApplicable, String tdsSection,
            String msmeCategory, String udyamNo, Integer msmeAgreementDays) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyTaxView")
    public record TaxView(UUID partyId, String partyType, String gstin, String pan, boolean relatedParty,
            boolean tdsApplicable, String tdsSection, String msmeCategory, String udyamNo, Integer msmeAgreementDays,
            int msmeMaxDays, boolean hasUdyamCertificate, long version, List<LookupItem> tdsSections, List<LookupItem> msmeCategories) {
    }

    @Transactional(readOnly = true)
    public TaxView get(UUID partyId) {
        return view(partyId, load(TenantContext.requireTenantId(), partyId));
    }

    @Transactional
    public TaxView set(UUID partyId, TaxInput in, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row before = load(tenantId, partyId);
        if (before.merged()) {
            throw PartyMergeService.merged();
        }
        // A masked PAN sent back unchanged (the person may not see it in full, PLT-36) keeps the stored one.
        String pan = blankToNull(in.pan()) == null ? null : com.setupsworks.marunthagam.common.crypto.Masking.isMaskOf(in.pan().trim().toUpperCase(Locale.ROOT), before.pan()) ? before.pan() : in.pan().trim().toUpperCase(Locale.ROOT);
        if (pan != null && !PAN.matcher(pan).matches()) {
            throw unprocessable("PARTY_PAN_INVALID", "Enter a 10-character PAN like ABCDE1234F.");
        }
        if (pan != null && before.gstin() != null && !before.gstin().substring(2, 12).equals(pan)) {
            throw unprocessable("PARTY_PAN_GSTIN_MISMATCH", "The PAN must match characters 3 to 12 of the GSTIN.");
        }
        String section = in.tdsApplicable() ? blankToNull(in.tdsSection()) : null;
        if (in.tdsApplicable() && (section == null || !lookups.contains(SECTIONS, section))) {
            throw unprocessable("PARTY_TDS_SECTION_REQUIRED", "Choose the TDS section from the list.");
        }
        String category = blankToNull(in.msmeCategory());
        String udyam = blankToNull(in.udyamNo()) == null ? null : in.udyamNo().trim().toUpperCase(Locale.ROOT);
        Integer agreement = in.msmeAgreementDays();
        if (category != null && !"SUPPLIER".equals(before.partyType())) {
            throw unprocessable("PARTY_MSME_SUPPLIER_ONLY", "MSME details apply to suppliers only.");
        }
        if (category != null && !lookups.contains(CATEGORIES, category)) {
            throw unprocessable("PARTY_MSME_CATEGORY_INVALID", "Choose the MSME category from the list.");
        }
        boolean msme = "MICRO".equals(category) || "SMALL".equals(category) || "MEDIUM".equals(category);
        if (udyam != null && (!UDYAM.matcher(udyam).matches() || !msme)) {
            throw unprocessable("PARTY_UDYAM_INVALID", msme ? "Enter the Udyam number like UDYAM-TN-00-0000000."
                    : "A Udyam number goes with a micro, small or medium category.");
        }
        if (agreement != null) {
            int max = settings.number(MAX_DAYS);
            if (!("MICRO".equals(category) || "SMALL".equals(category)) || agreement < 1 || agreement > max) {
                throw unprocessable("PARTY_MSME_AGREEMENT_INVALID",
                        "Agreed payment days apply to micro and small suppliers, from 1 to " + max + ".");
            }
        }
        Row to = new Row(before.partyType(), before.version(), before.gstin(), false, pan, in.relatedParty(),
                in.tdsApplicable(), section, category, udyam, agreement);
        if (!store.set(tenantId, partyId, to, version, TenantContext.userId().orElse(null), clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        Map<String, Object> was = new LinkedHashMap<>();
        Map<String, Object> now = new LinkedHashMap<>();
        diff(was, now, "pan", before.pan(), pan);
        diff(was, now, "relatedParty", before.relatedParty(), in.relatedParty());
        diff(was, now, "tdsApplicable", before.tdsApplicable(), in.tdsApplicable());
        diff(was, now, "tdsSection", before.tdsSection(), section);
        diff(was, now, "msmeCategory", before.msmeCategory(), category);
        diff(was, now, "udyamNo", before.udyamNo(), udyam);
        diff(was, now, "msmeAgreementDays", before.agreementDays(), agreement);
        if (!now.isEmpty()) {
            audit.record(AuditEvent.of(AuditAction.UPDATE,
                    "SUPPLIER".equals(before.partyType()) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, partyId,
                    "Changed the income-tax and MSME details").before(was).after(now));
        }
        return view(partyId, load(tenantId, partyId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MsmeSupplier> msmeSuppliers(UUID tenantId) {
        return store.protectedSuppliers(tenantId).stream()
                .map(m -> new MsmeSupplier(m.id(), m.name(), m.category(), m.udyamNo(), m.agreementDays())).toList();
    }

    /** The certificate of the Udyam registration: PDF, JPEG or PNG up to 5 MB, for a micro, small or medium supplier. */
    @Transactional
    public void uploadCertificate(UUID partyId, String fileName, byte[] bytes) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = load(tenantId, partyId);
        if (row.merged()) {
            throw PartyMergeService.merged();
        }
        if (!"SUPPLIER".equals(row.partyType()) || row.udyamNo() == null) {
            throw unprocessable("PARTY_UDYAM_REQUIRED", "Save the supplier's Udyam number first, then upload its certificate.");
        }
        StoredFileInfo saved = files.put("PARTY_UDYAM", fileName, bytes, Set.of(FileKind.PDF, FileKind.JPEG, FileKind.PNG), 5L * 1024 * 1024);
        store.setCertificate(tenantId, partyId, saved.id(), TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, partyId, "Uploaded the Udyam certificate")
                .after(Map.of("udyamNo", row.udyamNo(), "certificateFileId", saved.id())));
    }

    @Transactional
    public void removeCertificate(UUID partyId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = load(tenantId, partyId);
        if (row.merged()) {
            throw PartyMergeService.merged();
        }
        UUID file = store.certificateId(tenantId, partyId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_UDYAM_CERTIFICATE_NOT_FOUND", "No certificate has been uploaded."));
        store.setCertificate(tenantId, partyId, null, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, partyId, "Removed the Udyam certificate")
                .before(Map.of("certificateFileId", file)));
    }

    @Transactional(readOnly = true)
    public StoredFileContent openCertificate(UUID partyId) {
        UUID tenantId = TenantContext.requireTenantId();
        load(tenantId, partyId);
        UUID file = store.certificateId(tenantId, partyId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_UDYAM_CERTIFICATE_NOT_FOUND", "No certificate has been uploaded."));
        return files.get(file).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_UDYAM_CERTIFICATE_NOT_FOUND", "This certificate is no longer available."));
    }

    private Row load(UUID tenantId, UUID partyId) {
        Row row = store.find(tenantId, partyId).filter(r -> !"DOCTOR".equals(r.partyType()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND",
                        "This supplier or customer doesn't exist."));
        permissions.require("SUPPLIER".equals(row.partyType()) ? SupplierListService.VIEW : CustomerListService.VIEW);
        return row;
    }

    private TaxView view(UUID partyId, Row r) {
        return new TaxView(partyId, r.partyType(), r.gstin(), permissions.has(com.setupsworks.marunthagam.common.crypto.Masking.PERMISSION) ? r.pan() : com.setupsworks.marunthagam.common.crypto.Masking.tail(r.pan()), r.relatedParty(), r.tdsApplicable(),
                r.tdsSection(), r.msmeCategory(), r.udyamNo(), r.agreementDays(), settings.number(MAX_DAYS),
                store.certificateId(TenantContext.requireTenantId(), partyId).isPresent(), r.version(),
                lookups.options(SECTIONS), lookups.options(CATEGORIES));
    }

    private static void diff(Map<String, Object> was, Map<String, Object> now, String key, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            was.put(key, before);
            now.put(key, after);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
