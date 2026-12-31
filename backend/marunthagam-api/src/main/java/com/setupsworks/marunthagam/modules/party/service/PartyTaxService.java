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

import com.setupsworks.marunthagam.common.crypto.Masking;
import com.setupsworks.marunthagam.common.error.ErrorKind;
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
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.TaxDetails;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyTaxRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTaxResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyTaxMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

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

    static final String SECTIONS = "tds_section";
    static final String CATEGORIES = "msme_category";
    static final String MAX_DAYS = "party.msme_max_days";
    private static final Set<String> DAYS_CATEGORIES = Set.of("MICRO", "SMALL");
    private static final Set<String> UDYAM_CATEGORIES = Set.of("MICRO", "SMALL", "MEDIUM");
    private static final Pattern PAN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
    private static final Pattern UDYAM = Pattern.compile("^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$");
    private static final long CERTIFICATE_BYTES = 5L * 1024 * 1024;

    private final PartyAccess access;
    private final PartyRepository parties;
    private final PartyTaxMapper mapper;
    private final PartyPan pans;
    private final FileStore files;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyTaxService(PartyAccess access, PartyRepository parties, PartyTaxMapper mapper, PartyPan pans, FileStore files,
            LookupLists lookups, SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.access = access;
        this.parties = parties;
        this.mapper = mapper;
        this.pans = pans;
        this.files = files;
        this.lookups = lookups;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PartyTaxResponse get(UUID partyId) {
        Party party = access.read(partyId);
        return response(party, pans.open(party));
    }

    @Transactional
    public PartyTaxResponse set(UUID partyId, PartyTaxRequest in, long version) {
        Party party = access.forChange(partyId);
        String panBefore = pans.open(party);
        String pan = checkedPan(party, in.pan(), panBefore);
        String section = in.tdsApplicable() ? blankToNull(in.tdsSection()) : null;
        if (in.tdsApplicable() && (section == null || !lookups.contains(SECTIONS, section))) {
            throw PartyErrors.refused("PARTY_TDS_SECTION_REQUIRED", "Choose the TDS section from the list.");
        }
        String category = blankToNull(in.msmeCategory());
        String udyam = upper(in.udyamNo());
        checkMsme(party, category, udyam, in.msmeAgreementDays());
        PartyAccess.requireVersion(party, version);
        Map<String, Object> before = auditValues(party, panBefore);
        party.changeTax(new TaxDetails(pans.store(party, pan), in.relatedParty(), in.tdsApplicable(), section, category,
                udyam, in.msmeAgreementDays()), userId(), clock.instant());
        parties.saveAndFlush(party);
        Map<String, Object> after = auditValues(party, pan);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (!after.isEmpty()) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, PartyAccess.auditEntity(party), partyId,
                    "Changed the income-tax and MSME details").before(before).after(after));
        }
        return response(party, pan);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MsmeSupplier> msmeSuppliers(UUID tenantId) {
        return parties.findMsmeProtected(tenantId).stream().map(p -> new MsmeSupplier(p.getId(), p.getName(),
                p.getMsmeCategory(), p.getUdyamNo(), p.getMsmeAgreementDays())).toList();
    }

    /** The certificate of the Udyam registration: PDF, JPEG or PNG up to 5 MB, for a micro, small or medium supplier. */
    @Transactional
    public void uploadCertificate(UUID partyId, String fileName, byte[] bytes) {
        Party party = access.forChange(partyId);
        if (!party.isSupplier() || party.getUdyamNo() == null) {
            throw PartyErrors.refused("PARTY_UDYAM_REQUIRED",
                    "Save the supplier's Udyam number first, then upload its certificate.");
        }
        StoredFileInfo saved = files.put("PARTY_UDYAM", fileName, bytes,
                Set.of(FileKind.PDF, FileKind.JPEG, FileKind.PNG), CERTIFICATE_BYTES);
        party.changeUdyamCertificate(saved.id(), userId(), clock.instant());
        parties.saveAndFlush(party);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, partyId, "Uploaded the Udyam certificate")
                .after(Map.of("udyamNo", party.getUdyamNo(), "certificateFileId", saved.id())));
    }

    @Transactional
    public void removeCertificate(UUID partyId) {
        Party party = access.forChange(partyId);
        UUID file = certificateOf(party);
        party.changeUdyamCertificate(null, userId(), clock.instant());
        parties.saveAndFlush(party);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, partyId, "Removed the Udyam certificate")
                .before(Map.of("certificateFileId", file)));
    }

    @Transactional(readOnly = true)
    public StoredFileContent openCertificate(UUID partyId) {
        return files.get(certificateOf(access.read(partyId)))
                .orElseThrow(() -> noCertificate("This certificate is no longer available."));
    }

    /** Null for no PAN. A masked PAN sent back unchanged (the person may not see it in full) keeps the stored one. */
    private static String checkedPan(Party party, String typed, String stored) {
        String pan = upper(typed);
        if (Masking.isMaskOf(pan, stored)) {
            pan = stored;
        }
        if (pan != null && !PAN.matcher(pan).matches()) {
            throw PartyErrors.refused("PARTY_PAN_INVALID", "Enter a 10-character PAN like ABCDE1234F.");
        }
        if (pan != null && party.getGstin() != null && !party.getGstin().substring(2, 12).equals(pan)) {
            throw PartyErrors.refused("PARTY_PAN_GSTIN_MISMATCH", "The PAN must match characters 3 to 12 of the GSTIN.");
        }
        return pan;
    }

    private void checkMsme(Party party, String category, String udyam, Integer agreementDays) {
        if (category != null && !party.isSupplier()) {
            throw PartyErrors.refused("PARTY_MSME_SUPPLIER_ONLY", "MSME details apply to suppliers only.");
        }
        if (category != null && !lookups.contains(CATEGORIES, category)) {
            throw PartyErrors.refused("PARTY_MSME_CATEGORY_INVALID", "Choose the MSME category from the list.");
        }
        boolean msme = category != null && UDYAM_CATEGORIES.contains(category);
        if (udyam != null && (!UDYAM.matcher(udyam).matches() || !msme)) {
            throw PartyErrors.refused("PARTY_UDYAM_INVALID", msme ? "Enter the Udyam number like UDYAM-TN-00-0000000."
                    : "A Udyam number goes with a micro, small or medium category.");
        }
        if (agreementDays != null) {
            int max = settings.number(MAX_DAYS);
            if (category == null || !DAYS_CATEGORIES.contains(category) || agreementDays < 1 || agreementDays > max) {
                throw PartyErrors.refused("PARTY_MSME_AGREEMENT_INVALID",
                        "Agreed payment days apply to micro and small suppliers, from 1 to " + max + ".");
            }
        }
    }

    private static UUID certificateOf(Party party) {
        if (party.getUdyamFileId() == null) {
            throw noCertificate("No certificate has been uploaded.");
        }
        return party.getUdyamFileId();
    }

    private static MarunthagamException noCertificate(String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_UDYAM_CERTIFICATE_NOT_FOUND", message);
    }

    private PartyTaxResponse response(Party party, String pan) {
        return mapper.toResponse(party, permissions.has(Masking.PERMISSION) ? pan : Masking.tail(pan),
                settings.number(MAX_DAYS), lookups.options(SECTIONS), lookups.options(CATEGORIES));
    }

    private static Map<String, Object> auditValues(Party p, String pan) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pan", pan);
        m.put("relatedParty", p.isRelatedParty());
        m.put("tdsApplicable", p.isTdsApplicable());
        m.put("tdsSection", p.getTdsSection());
        m.put("msmeCategory", p.getMsmeCategory());
        m.put("udyamNo", p.getUdyamNo());
        m.put("msmeAgreementDays", p.getMsmeAgreementDays());
        return m;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String upper(String s) {
        return s == null || s.isBlank() ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }
}
