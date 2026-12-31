package com.setupsworks.marunthagam.modules.sales.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the counter asks about the people and medicines on a bill (POS-05, POS-23, POS-30, CMP-13). Implemented by
 * {@code compliance}, which already depends on sales. No permission check: the caller checked that it may bill.
 */
public interface DispensingFacts {

    record DoctorRef(UUID id, String name, String regNo, String clinic) {
    }

    Optional<DoctorRef> doctor(UUID tenantId, UUID id);

    /** Active doctors whose name, registration number, clinic or phone contains {@code q}. */
    List<DoctorRef> doctors(UUID tenantId, String q, int limit);

    /** Medicines of {@code itemIds} the business's own schedule rules say need a prescription. */
    Set<UUID> needPrescription(Collection<UUID> itemIds);

    /** Medicines of {@code itemIds} whose schedule keeps a register, so the patient's name is needed. */
    Set<UUID> needPatientName(Collection<UUID> itemIds);

    /** The notice a customer agrees to before health notes are kept (POS-31); empty until it is set up. */
    Optional<String> healthConsentText();

    /** Customers with a health record: their medicines are checked against it, so a counter that is cut off can't bill them. */
    Set<UUID> withHealthRecord(UUID tenantId);

    enum WarningKind { ALLERGY, DUPLICATE, INTERACTION }

    /**
     * {@code key} is the same for the same finding, so a confirmation can be matched to it. {@code message} never says
     * what the customer is allergic to: that stays in the patient profile.
     */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PosSafetyWarning")
    record Warning(String key, WarningKind kind, String message, List<UUID> itemIds, List<String> medicines) {
    }

    /** {@code interactionsChecked} false: the drug reference is off or did not answer. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PosSafety")
    record Safety(List<Warning> warnings, boolean interactionsChecked) {
    }

    /**
     * {@code cachedOnly}: never calls a provider, for use while posting. Reading the customer's allergies is written to
     * their access log.
     */
    Safety safety(UUID tenantId, UUID partyId, Collection<UUID> itemIds, boolean cachedOnly);
}
