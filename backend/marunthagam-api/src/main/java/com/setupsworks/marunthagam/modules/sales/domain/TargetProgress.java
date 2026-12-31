package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;

/** How far a target is today. {@code achieved} is in the target's own measure; {@code incentive} is null when it pays none. */
public record TargetProgress(TargetState state, BigDecimal achieved, BigDecimal percent, boolean reached, BigDecimal netSales,
        BigDecimal incentive) {
}
