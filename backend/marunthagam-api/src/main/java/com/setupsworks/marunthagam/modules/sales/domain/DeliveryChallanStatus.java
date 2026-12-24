package com.setupsworks.marunthagam.modules.sales.domain;

/** Where a delivery challan's parcels are. Declared in lifecycle order: the dispatch register and the dashboard count in this order. */
public enum DeliveryChallanStatus {
    PACKED("Packed"), DISPATCHED("Dispatched"), DELIVERED("Delivered"), CANCELLED("Cancelled");

    private final String label;

    DeliveryChallanStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Handed to a transporter or the delivery person. */
    public boolean canDispatch() {
        return this == PACKED;
    }

    /** The customer's acknowledgement. */
    public boolean canDeliver() {
        return this == DISPATCHED;
    }

    /** The L.R. number often arrives after the lorry has left, so it can be added once dispatched. */
    public boolean canUpdateLr() {
        return this == DISPATCHED;
    }

    /** Only before it has left: a dispatched parcel is delivered or returned, not cancelled. */
    public boolean canCancel() {
        return this == PACKED;
    }
}
