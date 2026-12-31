package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What a composition company pays and when, from a date on; the same for every business, never written here. */
@Entity
@Immutable
@Table(name = "composition_return_rule")
public class CompositionRule {

    @Id
    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "cgst_percent", precision = 6, scale = 3)
    private BigDecimal cgstPercent;

    @Column(name = "sgst_percent", precision = 6, scale = 3)
    private BigDecimal sgstPercent;

    @Column(name = "cmp08_due_day")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int cmp08DueDay;

    @Column(name = "gstr4_due_month")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int gstr4DueMonth;

    @Column(name = "gstr4_due_day")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int gstr4DueDay;

    /** Goods and services on rows of their own. */
    @Column(name = "goods_services_rows")
    private boolean split;

    protected CompositionRule() {
    }

    public BigDecimal getCgstPercent() {
        return cgstPercent;
    }

    public BigDecimal getSgstPercent() {
        return sgstPercent;
    }

    public int getCmp08DueDay() {
        return cmp08DueDay;
    }

    public int getGstr4DueMonth() {
        return gstr4DueMonth;
    }

    public int getGstr4DueDay() {
        return gstr4DueDay;
    }

    public boolean isSplit() {
        return split;
    }
}
