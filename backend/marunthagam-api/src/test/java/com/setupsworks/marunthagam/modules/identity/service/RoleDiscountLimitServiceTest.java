package com.setupsworks.marunthagam.modules.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The percentage rule of a role's discount limit: 0 to 100, at most 2 decimals, stored at scale 2, never rounded. */
class RoleDiscountLimitServiceTest {

    @Test
    void nullClearsTheLimit() {
        assertThat(RoleDiscountLimitService.normalise(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "10", "10.5", "12.50", "99.99", "100", "100.00", "7.10" })
    void validValuesGetScaleTwo(String text) {
        BigDecimal v = RoleDiscountLimitService.normalise(new BigDecimal(text));
        assertThat(v.scale()).isEqualTo(2);
        assertThat(v).isEqualByComparingTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = { "-0.01", "100.01", "101", "10.555", "0.001" })
    void outOfRangeOrTooPreciseIsRefusedNotRounded(String text) {
        assertThatThrownBy(() -> RoleDiscountLimitService.normalise(new BigDecimal(text)))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("IDENTITY_DISCOUNT_LIMIT_INVALID"));
    }
}
