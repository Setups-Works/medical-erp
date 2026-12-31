package com.setupsworks.marunthagam.modules.hospital;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.hospital.domain.FhirPrescription;
import com.setupsworks.marunthagam.modules.hospital.domain.IndentProgress;
import com.setupsworks.marunthagam.modules.hospital.domain.IndentProgress.Quantity;
import com.setupsworks.marunthagam.modules.hospital.domain.Split;

import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

class SplitAndProgressTest {

    @Test
    void theSharesAlwaysAddUpToTheBill() {
        Split s = Split.of(new BigDecimal("100.01"), new BigDecimal("12.50"), true);
        assertThat(s.patient()).isEqualByComparingTo("12.50");
        assertThat(s.patient().add(s.payer())).isEqualByComparingTo("100.01");
        assertThat(Split.of(new BigDecimal("50"), new BigDecimal("10"), false).patient()).isEqualByComparingTo("50.00");
    }

    @Test
    void anIndentIsIssuedOnlyWhenEveryLineIsCovered() {
        UUID a = UUID.randomUUID();
        List<Quantity> asked = List.of(new Quantity(a, BigDecimal.valueOf(2)), new Quantity(a, BigDecimal.ONE));
        assertThat(IndentProgress.status(asked, List.of())).isEqualTo("OPEN");
        assertThat(IndentProgress.status(asked, List.of(new Quantity(a, BigDecimal.valueOf(2))))).isEqualTo("PARTIAL");
        assertThat(IndentProgress.status(asked, List.of(new Quantity(a, BigDecimal.valueOf(3))))).isEqualTo("ISSUED");
        assertThat(IndentProgress.status(List.of(new Quantity(null, BigDecimal.ONE)), List.of(new Quantity(a, BigDecimal.TEN)))).isEqualTo("PARTIAL");
    }

    @Test
    void aBundleWithoutAPatientOrMedicineIsRefused() {
        JsonMapper json = JsonMapper.builder().build();
        assertThatThrownBy(() -> FhirPrescription.read(json.readTree("{\"resourceType\":\"Patient\"}"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FhirPrescription.read(json.readTree("{\"resourceType\":\"Bundle\",\"id\":\"1\",\"entry\":[]}"))).isInstanceOf(IllegalArgumentException.class);
    }
}
