package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;

class DoctorRulesTest {

    @Test
    void tidiesText() {
        assertThat(DoctorRules.tidy("  Dr.   Test  Doctor ")).isEqualTo("Dr. Test Doctor");
        assertThat(DoctorRules.tidy("   ")).isNull();
        assertThat(DoctorRules.tidy(null)).isNull();
    }

    @Test
    void registrationNumberAndCouncilComeTogether() {
        assertThatCode(() -> DoctorRules.registration(null, null)).doesNotThrowAnyException();
        assertThatCode(() -> DoctorRules.registration("TEST-1", "33")).doesNotThrowAnyException();
        assertThatThrownBy(() -> DoctorRules.registration("TEST-1", null)).isInstanceOf(MarunthagamException.class)
                .hasMessage("Choose the state council that issued this registration number.");
        assertThatThrownBy(() -> DoctorRules.registration(null, "33")).isInstanceOf(MarunthagamException.class)
                .hasMessage("Enter the registration number, or clear the state council.");
    }

    @Test
    void anAddressIsAllOrNothing() {
        assertThatCode(() -> DoctorRules.address(null, null, null, null, null, null)).doesNotThrowAnyException();
        assertThatCode(() -> DoctorRules.address("1 Test Street", null, "600001", "33", null, "Chennai"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> DoctorRules.address(null, null, null, null, null, "Chennai"))
                .hasMessage("Enter the first line of the address.");
        assertThatThrownBy(() -> DoctorRules.address("1 Test Street", null, null, "33", null, "Chennai"))
                .hasMessage("Enter a 6-digit PIN code.");
        assertThatThrownBy(() -> DoctorRules.address("1 Test Street", null, "600001", null, null, "Chennai"))
                .hasMessage("Choose the state.");
        assertThatThrownBy(() -> DoctorRules.address("1 Test Street", null, "600001", "33", null, null))
                .hasMessage("Enter the city.");
    }

    @Test
    void phoneAndPinShapes() {
        assertThat("9876543210".matches(DoctorRules.PHONE_PATTERN)).isTrue();
        assertThat("".matches(DoctorRules.PHONE_PATTERN)).isTrue();
        assertThat("5876543210".matches(DoctorRules.PHONE_PATTERN)).isFalse();
        assertThat("600001".matches(DoctorRules.PIN_PATTERN)).isTrue();
        assertThat("060001".matches(DoctorRules.PIN_PATTERN)).isFalse();
    }
}
