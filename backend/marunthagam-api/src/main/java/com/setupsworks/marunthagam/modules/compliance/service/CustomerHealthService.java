package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.repository.CustomerHealthStore;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * A retail customer's patient profile (PTY-02, PTY-30): gender, age (date of birth or year), allergies, long-term
 * conditions, regular doctor and ABHA number, kept only with the patient's recorded consent (DPDP). Encrypted in the patient vault; reading needs
 * {@code compliance.patient.read} and a purpose, which is logged; changing needs {@code compliance.patient.manage}. The
 * values never reach a log or the audit trail: the audit says only which fields changed.
 */
@Service
public class CustomerHealthService {

    public static final String READ = "compliance.patient.read";
    public static final String MANAGE = "compliance.patient.manage";

    static final int ALLERGIES_MAX = 500;
    static final int EARLIEST_BIRTH_YEAR = 1900;
    static final int DOCTOR_MAX = 120;

    private final CustomerHealthStore store;
    private final CustomerLookup customers;
    private final PatientVaultCipher cipher;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    CustomerHealthService(CustomerHealthStore store, CustomerLookup customers, PatientVaultCipher cipher,
            PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.customers = customers;
        this.cipher = cipher;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    public record GenderOption(String code, String label) {
    }

    /**
     * What may be shown without a purpose: whether anything is recorded, whether consent is, the choices for the form,
     * and the wording of the current consent (the notice that comes before asking, DPDP s.5).
     */
    public record HealthStatus(boolean recorded, boolean consentRecorded, Instant consentAt, String consentVersion,
            String consentText, String currentConsentVersion, List<GenderOption> genders) {
    }

    /** {@code toString} never shows the values. */
    public record Health(String gender, Integer birthYear, LocalDate birthDate, String allergies,
            String chronicConditions, String regularDoctor, String abhaNumber, Instant consentAt, String consentVersion,
            Long version) {
        @Override
        public String toString() {
            return "Health[version=" + version + "]";
        }
    }

    /** What the person typed. {@code consent} is the clear affirmative act, needed once, before anything is kept. */
    public record HealthInput(String gender, Integer birthYear, LocalDate birthDate, String allergies,
            String chronicConditions, String regularDoctor, String abhaNumber, boolean consent) {
        @Override
        public String toString() {
            return "HealthInput";
        }
    }

    private record Payload(String gender, Integer birthYear, LocalDate birthDate, String allergies,
            String chronicConditions, String regularDoctor, String abhaNumber) {
        boolean empty() {
            return gender == null && birthYear == null && birthDate == null && allergies == null
                    && chronicConditions == null && regularDoctor == null && abhaNumber == null;
        }
    }

    /** The wording shown before asking for consent: the newest one. Not about any customer, so no permission is needed. */
    @Transactional(readOnly = true)
    public java.util.Optional<String> currentConsentText() {
        var texts = store.consentTexts();
        return texts.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of((String) texts.getLast().get("label"));
    }

    @Transactional(readOnly = true)
    public HealthStatus status(UUID customerId) {
        permissions.require(READ);
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        List<GenderOption> genders = store.genders().stream()
                .map((Map<String, Object> m) -> new GenderOption((String) m.get("code"), (String) m.get("label"))).toList();
        var row = store.find(tenantId, customerId);
        var texts = store.consentTexts();
        String current = texts.isEmpty() ? null : (String) texts.get(texts.size() - 1).get("code");
        String shown = row.map(CustomerHealthStore.Row::consentVersion).orElse(current);
        String text = texts.stream().filter(m -> m.get("code").equals(shown)).map(m -> (String) m.get("label")).findFirst()
                .orElse(null);
        return new HealthStatus(row.isPresent(), row.map(r -> r.consentAt() != null).orElse(false),
                row.map(CustomerHealthStore.Row::consentAt).orElse(null),
                row.map(CustomerHealthStore.Row::consentVersion).orElse(null), text, current, genders);
    }

    /** Writes the access record in the same transaction as the read, so nothing is shown unlogged. */
    @Transactional
    public Health read(UUID customerId, PrescriptionAccessPurpose purpose) {
        permissions.require(READ);
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        store.recordAccess(tenantId, customerId, TenantContext.userId().orElseThrow(), purpose.name(), clock.instant());
        return store.find(tenantId, customerId).map(row -> {
            Payload p = open(tenantId, row);
            return new Health(p.gender(), p.birthYear(), p.birthDate(), p.allergies(), p.chronicConditions(),
                    p.regularDoctor(), p.abhaNumber(), row.consentAt(), row.consentVersion(), row.version());
        }).orElseGet(() -> new Health(null, null, null, null, null, null, null, null, null, null));
    }

    /** Who has a profile at all; nothing in it is read, so nothing goes in the access log. */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> withRecord(UUID tenantId) {
        return java.util.Set.copyOf(store.withProfile(tenantId));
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
        Optional<String> note = store.find(tenantId, customerId).map(row -> open(tenantId, row).allergies());
        if (note.isPresent()) {
            store.recordAccess(tenantId, customerId, TenantContext.userId().orElseThrow(),
                    PrescriptionAccessPurpose.DISPENSING.name(), clock.instant());
        }
        return note;
    }

    /**
     * {@code version} is the one that was read; null only when nothing is recorded yet. Returns the new version. Nothing
     * is kept without the patient's consent: given now ({@code consent}) or recorded before.
     */
    @Transactional
    public long save(UUID customerId, HealthInput in, Long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        if (customers.find(tenantId, customerId).map(CustomerLookup.CustomerRef::merged).orElse(false)) {
            throw MergedParty.refusal();
        }
        String sex = blankToNull(in.gender());
        if (sex != null && store.genders().stream().noneMatch(m -> sex.equals(m.get("code")))) {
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

        store.lock(tenantId, customerId);
        CustomerHealthStore.Row current = store.find(tenantId, customerId).orElse(null);
        if (current == null ? version != null : !Objects.equals(version, current.version())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Payload before = current == null ? new Payload(null, null, null, null, null, null, null) : open(tenantId, current);
        Payload next = new Payload(sex, year, born, note, chronic, doctor, abha);
        boolean consented = current != null && current.consentAt() != null;
        String consentNow = null;
        if (!next.empty() && !consented) {
            if (!in.consent()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_CONSENT_REQUIRED",
                        "Ask the customer to agree before their health details are kept.");
            }
            var texts = store.consentTexts();
            consentNow = texts.isEmpty() ? null : (String) texts.get(texts.size() - 1).get("code");
            if (consentNow == null) {
                throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_CONSENT_NOT_CONFIGURED",
                        "The consent wording is not set up. Ask the owner.");
            }
        }
        if (before.equals(next) && current != null && consentNow == null) {
            return current.version();
        }
        UUID id = current == null ? Uuids.v7() : current.id();
        store.save(tenantId, customerId, id, cipher.seal(tenantId, id, json.writeValueAsBytes(next)), consentNow,
                TenantContext.userId().orElse(null), clock.instant());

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
        return current == null ? 0 : current.version() + 1;
    }

    /** The customer withdraws consent: the profile is erased (DPDP s.6); the log of who looked stays. */
    @Transactional
    public void withdrawConsent(UUID customerId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        if (store.find(tenantId, customerId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_HEALTH_NOT_FOUND", "Nothing is recorded for this customer.");
        }
        store.lock(tenantId, customerId);
        store.erase(tenantId, customerId);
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

    private Payload open(UUID tenantId, CustomerHealthStore.Row row) {
        return json.readValue(cipher.open(tenantId, row.id(), row.ciphertext(), row.nonce(), row.wrappedKey(), row.keyId()),
                Payload.class);
    }

    private void retail(UUID tenantId, UUID customerId) {
        if (!customers.isRetail(tenantId, customerId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND",
                    "This retail customer doesn't exist.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
