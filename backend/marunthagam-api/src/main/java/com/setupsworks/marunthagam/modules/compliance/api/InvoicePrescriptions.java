package com.setupsworks.marunthagam.modules.compliance.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Read-only view of the prescriptions that are linked to a given set of sales invoices, for the customer history page
 * (CRM-01, in reporting). A prescription has no customer of its own: it belongs to a customer only through the sale it
 * was linked to (POS-06), so the caller passes that customer's invoice ids.
 * <p>
 * Unlike the other facades this one does its own permission, purpose and audit work, because it opens prescription
 * metadata exactly as the prescription list does: {@code compliance.prescription.view} is required, a closed access
 * purpose is required, only prescriptions of branches the viewer works at are returned, one access event is written
 * per prescription listed and each is audited (purpose only). No patient name, address, drug or file is read.
 */
public interface InvoicePrescriptions {

    /** Metadata only (the same fields the prescription list shows, no patient field). */
    record Item(UUID id, LocalDate rxDate, String schedule, String rxNumber, UUID branchId, UUID invoiceId,
            String invoiceNumber, UUID doctorId, String doctorName) {
    }

    /** One prescriber and how many of the matching prescriptions name them (the name as copied onto the prescription). */
    record DoctorCount(UUID doctorId, String doctorName, long prescriptions) {
    }

    /**
     * {@code items} is one page, newest first; {@code doctors} counts every matching prescription (not only the page),
     * most prescriptions first; {@code withoutDoctor} counts those that name no prescriber.
     */
    record Result(List<Item> items, long totalItems, List<DoctorCount> doctors, long withoutDoctor) {
    }

    /** Whether the signed-in person holds the prescription view permission (no data is read, nothing is logged). */
    boolean mayView();

    /**
     * 403 COMMON_PERMISSION_DENIED without the permission; 400 COMPLIANCE_ACCESS_PURPOSE_INVALID for a purpose outside
     * the closed list (DISPENSING, CUSTOMER_REQUEST, LEGAL_INSPECTION, PHARMACY_AUDIT, OTHER).
     */
    Result forInvoices(UUID tenantId, Collection<UUID> invoiceIds, String purpose, int offset, int limit);
}
