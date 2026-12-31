package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The totals every return, credit note and debit note carries, exact to 4 decimals. */
@Embeddable
public class NoteTotals {

    @Column(name = "taxable_total", nullable = false)
    private BigDecimal taxable;

    @Column(name = "cgst_total", nullable = false)
    private BigDecimal cgst;

    @Column(name = "sgst_total", nullable = false)
    private BigDecimal sgst;

    @Column(name = "igst_total", nullable = false)
    private BigDecimal igst;

    @Column(name = "cess_total", nullable = false)
    private BigDecimal cess;

    @Column(name = "round_off", nullable = false)
    private BigDecimal roundOff;

    @Column(name = "grand_total", nullable = false)
    private BigDecimal grand;

    protected NoteTotals() {
    }

    public NoteTotals(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess,
            BigDecimal roundOff, BigDecimal grand) {
        this.taxable = taxable;
        this.cgst = cgst;
        this.sgst = sgst;
        this.igst = igst;
        this.cess = cess;
        this.roundOff = roundOff;
        this.grand = grand;
    }

    /** Before any GST is worked out: the grand total is the taxable total. */
    public static NoteTotals untaxed(BigDecimal taxable) {
        return new NoteTotals(taxable, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, taxable);
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getCgst() {
        return cgst;
    }

    public BigDecimal getSgst() {
        return sgst;
    }

    public BigDecimal getIgst() {
        return igst;
    }

    /** CGST, SGST and IGST together. */
    public BigDecimal getGst() {
        return cgst.add(sgst).add(igst);
    }

    public BigDecimal getCess() {
        return cess;
    }

    public BigDecimal getRoundOff() {
        return roundOff;
    }

    public BigDecimal getGrand() {
        return grand;
    }
}
