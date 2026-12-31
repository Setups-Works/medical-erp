package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.CustomerHealth;
import com.setupsworks.marunthagam.modules.compliance.domain.CustomerHealthAccess;
import com.setupsworks.marunthagam.modules.compliance.domain.HealthProfile;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.domain.SealedText;
import com.setupsworks.marunthagam.modules.compliance.dto.request.HealthRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.GenderOptionResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.HealthResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.HealthStatusResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.CustomerHealthMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.CustomerHealthAccessRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.CustomerHealthRepository;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * A retail customer's patient profile (PTY-02, PTY-30): gender, age (date of birth or year), allergies, long-term
 * conditions, regular doctor and ABHA number, kept only with the patient's recorded consent (DPDP). Encrypted in the patient vault; reading needs
 * a purpose, which is logged; changing needs {@code compliance.patient.manage}. The
 * values never reach a log or the audit trail: the audit says only which fields changed.
 */
@Service
public class CustomerHealthService {

    public static final String READ = "compliance.patient.read";
    public static final String MANAGE = "compliance.patient.manage";

    static final int ALLERGIES_MAX = 500;
    static final int EARLIEST_BIRTH_YEAR = 1900;
    static final int DOCTOR_MAX = 120;

    private static final String GENDERS = "gender";
    private static final String CONSENT_TEXTS = "patient_consent";

    private final CustomerHealthRepository records;
    private final CustomerHealthAccessRepository accesses;
    private final CustomerHealthMapper mapper;
    private final LookupLists lookups;
    private final CustomerLookup customers;
    private final PatientVaultCipher cipher;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    CustomerHealthService(CustomerHealthRepository records, CustomerHealthAccessRepository accesses,
            CustomerHealthMapper mapper, LookupLists lookups, CustomerLookup customers, PatientVaultCipher cipher,
            PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.records = records;
        this.accesses = accesses;
        this.mapper = mapper;
        this.lookups = lookups;
        this.customers = customers;
        this.cipher = cipher;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** The wording shown before asking for consent: the newest one. Not about any customer, so no permission is needed. */
    @Transactional(readOnly = true)
    public Optional<String> currentConsentText() {
        return currentConsent().map(LookupLists.LookupItem::label);
    }

    @Transactional(readOnly = true)
    public HealthStatusResponse status(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        List<GenderOptionResponse> genders = lookups.options(GENDERS).stream()
                .map(o -> new GenderOptionResponse(o.code(), o.label())).toList();
        Optional<CustomerHealth> kept = records.findByTenantIdAndPartyId(tenantId, customerId);
        String current = currentConsent().map(LookupLists.LookupItem::code).orElse(null);
        String version = kept.map(CustomerHealth::getConsentVersion).orElse(null);
        String shown = version == null ? current : version;
        String text = lookups.options(CONSENT_TEXTS).stream().filter(o -> o.code().equals(shown))
                .map(LookupLists.LookupItem::label).findFirst().orElse(null);
        return new HealthStatusResponse(kept.isPresent(), kept.map(CustomerHealth::hasConsent).orElse(false),
                kept.map(CustomerHealth::getConsentAt).orElse(null), version, text, current, genders);
    }

    /** The newest wording; the option list is in version order. */
    private Optional<LookupLists.LookupItem> currentConsent() {
        List<LookupLists.LookupItem> texts = lookups.options(CONSENT_TEXTS);
        return texts.isEmpty() ? Optional.empty() : Optional.of(texts.getLast());
    }

    /** Writes the access record in the same transaction as the read, so nothing is shown unlogged. */
    @Transactional
    public HealthResponse read(UUID customerId, PrescriptionAccessPurpose purpose) {
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        logAccess(tenantId, customerId, purpose);
        return records.findByTenantIdAndPartyId(tenantId, customerId).map(h -> mapper.toResponse(open(tenantId, h), h))
                .orElseGet(() -> new HealthResponse(null, null, null, null, null, null, null, null, null, null));
    }

    private void logAccess(UUID tenantId, UUID customerId, PrescriptionAccessPurpose purpose) {
        accesses.save(new CustomerHealthAccess(tenantId, customerId, TenantContext.userId().orElseThrow(), purpose, clock.instant()));
    }

    /** Who has a profile at all; nothing in it is read, so nothing goes in the access log. */
    @Transactional(readOnly = true)
    public Set<UUID> withRecord(UUID tenantId) {
        return records.withProfile(tenantId);
    }

    /**
     * The allergy note for the safety check of a bill (CMP-13). No permission: the person billing never sees the note, only
     * that a medicine may match it. The read is logged like any other.
     */
    @Transactional
    public Optional<String> allergiesForDispensing(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!customers.isRetail(tenantId, customerId)) {
            return Optional.empty();
        }
        Optional<String> note = records.findByTenantIdAndPartyId(tenantId, customerId).map(h -> open(tenantId, h).allergies());
        if (note.isPresent()) {
            logAccess(tenantId, customerId, PrescriptionAccessPurpose.DISPENSING);
        }
        return note;
    }

    /**
     * {@code version} is the one that was read; null only when nothing is recorded yet. Returns the new version. Nothing
     * is kept without the patient's consent: given now ({@code consent}) or recorded before.
     */
    @Transactional
    public long save(UUID customerId, HealthRequest in, Long version) {
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        if (customers.find(tenantId, customerId).map(CustomerLookup.CustomerRef::merged).orElse(false)) {
            throw MergedParty.refusal();
        }
        String sex = blankToNull(in.gender());
        if (sex != null && !lookups.contains(GENDERS, sex)) {
            throw bad("COMPLIANCE_GENDER_INVALID", "Choose a gender from the list.");
        }
        LocalDate today = LocalDate.now(clock);
        Integer year = in.birthYear();
        LocalDate born = in.birthDate();
        if (born != null && (born.getYear() < EARLIEST_BIRTH_YEAR || born.isAfter(today))) {
            throw bad("COMPLIANCE_BIRTH_DATE_INVALID", "Enter a date of birth between 1900 and today.");
        }
        if (born != null && year != null && born.getYear() != year) {
            throw bad("COMPLIANCE_BIRTH_DATE_INVALID", "The birth year doesn't match the date of birth.");
        }
        if (born != null) {
            year = born.getYear();
        }
        if (year != null && (year < EARLIEST_BIRTH_YEAR || year > today.getYear())) {
            throw bad("COMPLIANCE_BIRTH_YEAR_INVALID", "Enter a birth year between 1900 and this year.");
        }
        String note = text(in.allergies(), ALLERGIES_MAX, "COMPLIANCE_ALLERGIES_INVALID", "Keep the allergy note under 500 characters.");
        String chronic = text(in.chronicConditions(), ALLERGIES_MAX, "COMPLIANCE_CONDITIONS_INVALID",
                "Keep the long-term conditions under 500 characters.");
        String doctor = text(in.regularDoctor(), DOCTOR_MAX, "COMPLIANCE_DOCTOR_INVALID", "Keep the doctor's name under 120 characters.");
        String abha = abha(in.abhaNumber());

        lock(tenantId, customerId);
        CustomerHealth current = records.findByTenantIdAndPartyId(tenantId, customerId).orElse(null);
        if (current == null ? version != null : !Objects.equals(version, current.getVersion())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        HealthProfile before = current == null ? HealthProfile.NOTHING : open(tenantId, current);
        HealthProfile next = new HealthProfile(sex, year, born, note, chronic, doctor, abha);
        boolean consented = current != null && current.hasConsent();
        String consentNow = null;
        if (!next.empty() && !consented) {
            if (!Boolean.TRUE.equals(in.consent())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_CONSENT_REQUIRED",
                        "Ask the customer to agree before their health details are kept.");
            }
            consentNow = currentConsent().map(LookupLists.LookupItem::code).orElse(null);
            if (consentNow == null) {
                throw new MarunthagamException(ErrorKind.UNAVAILABLE, "COMPLIANCE_CONSENT_NOT_CONFIGURED",
                        "The consent wording is not set up. Ask the owner.");
            }
        }
        if (before.equals(next) && current != null && consentNow == null) {
            return current.getVersion();
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        CustomerHealth kept = current == null ? new CustomerHealth(tenantId, customerId, userId, now) : current;
        kept.keep(SealedText.of(cipher.seal(tenantId, kept.getId(), json.writeValueAsBytes(next))), userId, now);
        if (consentNow != null) {
            kept.consented(consentNow, userId, now);
        }
        long saved = records.saveAndFlush(kept).getVersion();

        List<String> changed = new ArrayList<>();
        if (!Objects.equals(before.gender(), next.gender())) {
            changed.add("gender");
        }
        if (!Objects.equals(before.birthYear(), next.birthYear())) {
            changed.add("birthYear");
        }
        if (!Objects.equals(before.birthDate(), next.birthDate())) {
            changed.add("birthDate");
        }
        if (!Objects.equals(before.allergies(), next.allergies())) {
            changed.add("allergies");
        }
        if (!Objects.equals(before.chronicConditions(), next.chronicConditions())) {
            changed.add("chronicConditions");
        }
        if (!Objects.equals(before.regularDoctor(), next.regularDoctor())) {
            changed.add("regularDoctor");
        }
        if (!Objects.equals(before.abhaNumber(), next.abhaNumber())) {
            changed.add("abhaNumber");
        }
        if (consentNow != null) {
            changed.add("consent:" + consentNow);
        }
        audit.record(AuditEvent.of(current == null ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.CUSTOMER_HEALTH, customerId, "Changed a customer's health notes")
                .after(Map.of("changedFields", changed)));
        return saved;
    }

    /** The customer withdraws consent: the profile is erased (DPDP s.6); the log of who looked stays. */
    @Transactional
    public void withdrawConsent(UUID customerId) {
        permissions.require(MANAGE); // checked here too: a decided deletion request also ends up here
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        lock(tenantId, customerId);
        records.delete(records.findByTenantIdAndPartyId(tenantId, customerId)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_HEALTH_NOT_FOUND", "Nothing is recorded for this customer.")));
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.CUSTOMER_HEALTH, customerId,
                "Consent withdrawn: the customer's health notes were erased"));
    }

    private String text(String value, int max, String code, String message) {
        String v = blankToNull(value);
        if (v != null && (v.length() > max || v.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r'))) {
            throw bad(code, message);
        }
        return v;
    }

    /** An ABHA number is 14 digits (ABDM); spaces and hyphens typed between groups are dropped, so it is kept as digits. */
    private static String abha(String value) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        String digits = v.replaceAll("[\\s-]", "");
        if (!digits.matches("\\d{14}")) {
            throw bad("COMPLIANCE_ABHA_INVALID", "An ABHA number has 14 digits.");
        }
        return digits;
    }

    private HealthProfile open(UUID tenantId, CustomerHealth h) {
        SealedText p = h.getPayload();
        return json.readValue(cipher.open(tenantId, h.getId(), p.ciphertext(), p.nonce(), p.wrappedKey(), p.keyId()), HealthProfile.class);
    }

    private void lock(UUID tenantId, UUID customerId) {
        records.lock("customer_health:" + tenantId + ":" + customerId);
    }

    private void retail(UUID tenantId, UUID customerId) {
        if (!customers.isRetail(tenantId, customerId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND",
                    "This retail customer doesn't exist.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }
}
