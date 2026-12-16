package com.setupsworks.meno.modules.taxation.api;

/**
 * Intra- or inter-state supply, CALCULATIONS.md section 24 and RESEARCHED_ANSWERS R-54. Pure rule, no database. Java twin
 * of {@code placeOfSupply} in packages/billing-engine; both pass contracts/test-vectors/gst/place-of-supply.json.
 */
public final class PlaceOfSupply {

    public static final String INTRA = "INTRA_STATE";
    public static final String INTER = "INTER_STATE";

    private PlaceOfSupply() {
    }

    public record Result(String supplyState, String supplyType) {
        public boolean intraState() {
            return INTRA.equals(supplyType);
        }
    }

    /**
     * The state the goods are supplied to: the recipient's GSTIN state, else the recipient's state on record, else the
     * seller's own (a counter sale to a walk-in). Same as the seller's state is intra-state (CGST + SGST), else IGST.
     * {@code gstin} and {@code stateCode} may be null or blank.
     */
    public static Result determine(String branchState, String gstin, String stateCode) {
        String supply = hasText(gstin) && gstin.trim().length() >= 2 ? gstin.trim().substring(0, 2)
                : hasText(stateCode) ? stateCode.trim() : branchState;
        return new Result(supply, supply.equals(branchState) ? INTRA : INTER);
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
