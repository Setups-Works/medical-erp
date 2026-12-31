package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.List;
import java.util.UUID;

/**
 * A bill as the counter, a quotation or an offline computer asks for it, before it is priced. Texts are checked when it
 * is priced. {@code withOffers} false: a quotation keeps the price it promised, and a bill priced offline got no offers.
 */
public record CounterBill(UUID branchId, UUID partyId, String customerName, UUID prescriptionId, String billDiscountPct, List<Line> lines,
        List<Payment> payments, WalkIn walkIn, UUID doctorId, List<Service> services, List<String> safetyConfirmed, String couponCode,
        boolean withOffers, UUID pharmacistId) {

    /** {@code batchId} null: the earliest-expiry batch is to be chosen. */
    public record Line(UUID itemId, UUID batchId, String qty, String looseQty, String discountPct, String fefoReason, UUID convertedFromItemId) {
    }

    public record Service(UUID serviceId, String qty) {
    }

    public record Payment(String tender, String amount, String reference, UUID terminalId) {
    }

    /** POS-30: optional details of a walk-in, stored on the bill. A mobile needs the person's consent. */
    public record WalkIn(String mobile, Integer age, String gender, String address, boolean consent) {
    }

    /** The number a computer already printed on a bill, from its own series. */
    public record OfflineNumber(UUID deviceId, String docNo) {
    }

    public CounterBill {
        lines = lines == null ? List.of() : lines;
        payments = payments == null ? List.of() : payments;
        services = services == null ? List.of() : services;
        safetyConfirmed = safetyConfirmed == null ? List.of() : safetyConfirmed;
    }

    /** A quotation's: medicines only, without offers. */
    public static CounterBill ofQuotation(UUID branchId, UUID partyId, String customerName, String billDiscountPct, List<Line> lines, List<Payment> payments) {
        return new CounterBill(branchId, partyId, customerName, null, billDiscountPct, lines, payments, null, null, null, null, null, false, null);
    }

    /** A bill priced offline got no offers at the counter, so it gets none when it is posted (DSK-02). */
    public CounterBill withoutOffers() {
        return new CounterBill(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, walkIn, doctorId, services,
                safetyConfirmed, null, false, pharmacistId);
    }

    public CounterBill withLines(List<Line> next) {
        return new CounterBill(branchId, partyId, customerName, prescriptionId, billDiscountPct, next, payments, walkIn, doctorId, services,
                safetyConfirmed, couponCode, withOffers, pharmacistId);
    }

    public CounterBill withSafetyConfirmed(List<String> keys) {
        return new CounterBill(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, walkIn, doctorId, services,
                keys, couponCode, withOffers, pharmacistId);
    }
}
