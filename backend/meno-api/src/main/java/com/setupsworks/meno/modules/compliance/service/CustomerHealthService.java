package com.setupsworks.meno.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.compliance.domain.PatientVaultCipher;
import com.setupsworks.meno.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.meno.modules.compliance.repository.CustomerHealthStore;
import com.setupsworks.meno.modules.party.api.MergedParty;
import com.setupsworks.meno.modules.party.api.CustomerLookup;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * A retail customer's gender, birth year and allergy note (PTY-02). Encrypted in the patient vault; reading needs
 * {@code compliance.patient.read} and a purpose, which is logged; changing needs {@code compliance.patient.manage}. The
 * values never reach a log or the audit trail: the audit says only which fields changed.
 */
@Service
public class CustomerHealthService {

    public static final String READ = "compliance.patient.read";
    public static final String MANAGE = "compliance.patient.manage";

    static final int ALLERGIES_MAX = 500;
    static final int EARLIEST_BIRTH_YEAR = 1900;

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

    /** What may be shown without a purpose: whether anything is recorded, and the choices for the form. */
    public record HealthStatus(boolean recorded, List<GenderOption> genders) {
    }

    /** {@code toString} never shows the values. */
    public record Health(String gender, Integer birthYear, String allergies, Long version) {
        @Override
        public String toString() {
            return "Health[version=" + version + "]";
        }
    }

    private record Payload(String gender, Integer birthYear, String allergies) {
    }

    @Transactional(readOnly = true)
    public HealthStatus status(UUID customerId) {
        permissions.require(READ);
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        List<GenderOption> genders = store.genders().stream()
                .map((Map<String, Object> m) -> new GenderOption((String) m.get("code"), (String) m.get("label"))).toList();
        return new HealthStatus(store.find(tenantId, customerId).isPresent(), genders);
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
            return new Health(p.gender(), p.birthYear(), p.allergies(), row.version());
        }).orElseGet(() -> new Health(null, null, null, null));
    }

    /** {@code version} is the one that was read; null only when nothing is recorded yet. Returns the new version. */
    @Transactional
    public long save(UUID customerId, String gender, Integer birthYear, String allergies, Long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        retail(tenantId, customerId);
        if (customers.find(tenantId, customerId).map(CustomerLookup.CustomerRef::merged).orElse(false)) {
            throw MergedParty.refusal();
        }
        String sex = blankToNull(gender);
        if (sex != null && store.genders().stream().noneMatch(m -> sex.equals(m.get("code")))) {
            throw bad("COMPLIANCE_GENDER_INVALID", "Choose a gender from the list.");
        }
        if (birthYear != null && (birthYear < EARLIEST_BIRTH_YEAR || birthYear > LocalDate.now(clock).getYear())) {
            throw bad("COMPLIANCE_BIRTH_YEAR_INVALID", "Enter a birth year between 1900 and this year.");
        }
        String note = blankToNull(allergies);
        if (note != null && (note.length() > ALLERGIES_MAX || note.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r'))) {
            throw bad("COMPLIANCE_ALLERGIES_INVALID", "Keep the allergy note under 500 characters.");
        }

        store.lock(tenantId, customerId);
        CustomerHealthStore.Row current = store.find(tenantId, customerId).orElse(null);
        if (current == null ? version != null : !Objects.equals(version, current.version())) {
            throw new MenoException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Payload before = current == null ? new Payload(null, null, null) : open(tenantId, current);
        Payload next = new Payload(sex, birthYear, note);
        if (before.equals(next) && current != null) {
            return current.version();
        }
        UUID id = current == null ? Uuids.v7() : current.id();
        store.save(tenantId, customerId, id, cipher.seal(tenantId, id, json.writeValueAsBytes(next)),
                TenantContext.userId().orElse(null), clock.instant());

        List<String> changed = new ArrayList<>();
        if (!Objects.equals(before.gender(), next.gender())) {
            changed.add("gender");
        }
        if (!Objects.equals(before.birthYear(), next.birthYear())) {
            changed.add("birthYear");
        }
        if (!Objects.equals(before.allergies(), next.allergies())) {
            changed.add("allergies");
        }
        audit.record(AuditEvent.of(current == null ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.CUSTOMER_HEALTH, customerId, "Changed a customer's health notes")
                .after(Map.of("changedFields", changed)));
        return current == null ? 0 : current.version() + 1;
    }

    private Payload open(UUID tenantId, CustomerHealthStore.Row row) {
        return json.readValue(cipher.open(tenantId, row.id(), row.ciphertext(), row.nonce(), row.wrappedKey(), row.keyId()),
                Payload.class);
    }

    private void retail(UUID tenantId, UUID customerId) {
        if (!customers.isRetail(tenantId, customerId)) {
            throw new MenoException(HttpStatus.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND",
                    "This retail customer doesn't exist.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static MenoException bad(String code, String message) {
        return new MenoException(HttpStatus.BAD_REQUEST, code, message);
    }
}
