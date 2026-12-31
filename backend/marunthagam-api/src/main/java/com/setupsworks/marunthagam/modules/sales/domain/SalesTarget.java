package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;

/** A sales target (WHS-22). What it is about is fixed once saved; its number, dates, slabs and notes can change. */
@Entity
@Table(name = "sales_target")
public class SalesTarget extends TenantScopedEntity {

    /** What a target is about: the salesman, area, company or medicine its scope names, for one branch or all. */
    public record Subject(TargetScope scope, Salesman salesman, String area, SaleManufacturer manufacturer, SaleItem item,
            SaleBranch branch, TargetMeasure measure) {
    }

    /** What can be changed later; checked by the service, slabs in order. */
    public record Terms(BigDecimal target, LocalDate from, LocalDate to, IncentiveType incentiveType,
            List<SalesTargetRules.Slab> slabs, String notes) {
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TargetScope scope;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salesman_id", updatable = false)
    private Salesman salesman;

    @Column(updatable = false)
    private String area;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manufacturer_id", updatable = false)
    private SaleManufacturer manufacturer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id", updatable = false)
    private SaleItem item;

    /** Null: all branches. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", updatable = false)
    private SaleBranch branch;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TargetMeasure measure;

    @Column(nullable = false)
    private BigDecimal target;

    @Column(name = "period_from", nullable = false)
    private LocalDate from;

    @Column(name = "period_to", nullable = false)
    private LocalDate to;

    @Enumerated(EnumType.STRING)
    @Column(name = "incentive_type")
    private IncentiveType incentiveType;

    private String notes;

    @ElementCollection
    @CollectionTable(name = "sales_target_slab", joinColumns = @JoinColumn(name = "target_id"))
    @OrderBy("fromPercent")
    @BatchSize(size = 100)
    private List<SalesTargetSlab> slabs = new ArrayList<>();

    protected SalesTarget() {
    }

    public SalesTarget(UUID tenantId, Subject subject, Terms terms, UUID by, Instant now) {
        super(tenantId, by, now);
        this.scope = subject.scope();
        this.salesman = subject.salesman();
        this.area = subject.area();
        this.manufacturer = subject.manufacturer();
        this.item = subject.item();
        this.branch = subject.branch();
        this.measure = subject.measure();
        put(terms);
    }

    public void change(Terms terms, UUID by, Instant now) {
        touched(by, now);
        put(terms);
    }

    private void put(Terms t) {
        this.target = t.target();
        this.from = t.from();
        this.to = t.to();
        this.incentiveType = t.incentiveType();
        this.notes = t.notes();
        slabs.clear();
        t.slabs().forEach(s -> slabs.add(new SalesTargetSlab(getTenantId(), salesman.getId(), s)));
    }

    public Terms terms() {
        return new Terms(target, from, to, incentiveType, slabs.stream().map(SalesTargetSlab::slab).toList(), notes);
    }

    /** The salesman, area, company or medicine the target is about. */
    public String getName() {
        return switch (scope) {
            case SALESMAN -> salesman.getName();
            case AREA -> area;
            case COMPANY -> manufacturer.getName();
            case PRODUCT -> item.getName();
        };
    }

    public UUID getSalesmanId() {
        return salesman == null ? null : salesman.getId();
    }

    public String getSalesmanName() {
        return salesman == null ? null : salesman.getName();
    }

    public UUID getBranchId() {
        return branch == null ? null : branch.getId();
    }

    public String getBranchName() {
        return branch == null ? null : branch.getName();
    }

    public TargetScope getScope() {
        return scope;
    }

    public TargetMeasure getMeasure() {
        return measure;
    }

    public BigDecimal getTarget() {
        return target;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public IncentiveType getIncentiveType() {
        return incentiveType;
    }

    public String getNotes() {
        return notes;
    }
}
