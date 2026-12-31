package com.setupsworks.marunthagam.modules.trade;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.setupsworks.marunthagam.modules.trade.domain.InviteCodes;
import com.setupsworks.marunthagam.modules.trade.domain.TradeMaths;

class TradeMathsTest {

    @Test
    void amountsRoundHalfUpAtFourDecimalsLikeTheSalesOrder() {
        assertThat(TradeMaths.amount(new BigDecimal("20"), new BigDecimal("80"), new BigDecimal("10"))).isEqualTo("1440.0000");
        assertThat(TradeMaths.netRate(new BigDecimal("0.0001"), new BigDecimal("50"))).isEqualTo("0.0001");
        assertThat(TradeMaths.netRate(new BigDecimal("33.3333"), new BigDecimal("12.5"))).isEqualTo("29.1666");
    }

    @Test
    void aCodeIsReadTheSameHoweverItIsTyped() {
        String code = InviteCodes.next();
        assertThat(code).matches("[A-HJKMNP-Z2-9]{4}(-[A-HJKMNP-Z2-9]{4}){2}");
        assertThat(InviteCodes.normalise(" " + code.toLowerCase().replace('-', ' '))).isEqualTo(code.replace("-", ""));
        assertThat(InviteCodes.normalise(null)).isEmpty();
    }
}
