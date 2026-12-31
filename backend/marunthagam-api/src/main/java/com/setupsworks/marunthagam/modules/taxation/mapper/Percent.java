package com.setupsworks.marunthagam.modules.taxation.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;

/** A percentage as text with two places ("7.50"), so no client rounds it. */
public final class Percent {

    private Percent() {
    }

    public static String text(BigDecimal v) {
        return v == null ? null : TaxRules.show(v);
    }
}
