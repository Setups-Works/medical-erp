package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** How much of the year's tax is to be paid by a date, under a rule and scheme. Reference data. */
@Entity
@Immutable
@Table(name = "advance_tax_instalment")
public class AdvanceTaxInstalment {

    @Embeddable
    public record Key(@Column(name = "effective_from") LocalDate effectiveFrom, @Column(name = "scheme") String scheme,
            @JdbcTypeCode(SqlTypes.SMALLINT) @Column(name = "seq") int seq) {
    }

    @EmbeddedId
    private Key key;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "due_month", nullable = false)
    private int dueMonth;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "due_day", nullable = false)
    private int dueDay;

    @Column(name = "cumulative_percent", nullable = false)
    private BigDecimal cumulativePercent;

    protected AdvanceTaxInstalment() {
    }

    public Key getKey() {
        return key;
    }

    public int getDueMonth() {
        return dueMonth;
    }

    public int getDueDay() {
        return dueDay;
    }

    public BigDecimal getCumulativePercent() {
        return cumulativePercent;
    }
}
