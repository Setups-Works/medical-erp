package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The field rules and the status machine of a delivery challan, with no Spring and no database. */
class DeliveryChallanRulesTest {

    @Test
    void parcelsAreOneToNineHundredNinetyNine() {
        assertThat(DeliveryChallanRules.parcels(1)).isEqualTo(1);
        assertThat(DeliveryChallanRules.parcels(999)).isEqualTo(999);
        for (Integer bad : new Integer[] { null, 0, -1, 1000 }) {
            assertThatThrownBy(() -> DeliveryChallanRules.parcels(bad)).isInstanceOfSatisfying(MarunthagamException.class,
                    e -> assertThat(e.code()).isEqualTo("SALES_CHALLAN_PARCELS_INVALID"));
        }
    }

    @Test
    void vehicleNumberIsUpperCasedAndTidied() {
        assertThat(DeliveryChallanRules.vehicle("  tn 09   ab 1234 ")).isEqualTo("TN 09 AB 1234");
        assertThat(DeliveryChallanRules.vehicle("TN09AB1234")).isEqualTo("TN09AB1234");
        assertThat(DeliveryChallanRules.vehicle("   ")).isNull();
        assertThat(DeliveryChallanRules.vehicle(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = { "a", "abc", "TN!09", "-TN09AB1234", "ABCDEFGHIJKLMNOP", "TN_09" })
    void badVehicleNumbers(String text) {
        assertThatThrownBy(() -> DeliveryChallanRules.vehicle(text)).isInstanceOfSatisfying(MarunthagamException.class, e -> {
            assertThat(e.code()).isEqualTo("SALES_CHALLAN_VEHICLE_INVALID");
            assertThat(e.status().value()).isEqualTo(400);
        });
    }

    @Test
    void lrNumberIsTrimmedAndBounded() {
        assertThat(DeliveryChallanRules.lrNo("  LR-100 ")).isEqualTo("LR-100");
        assertThat(DeliveryChallanRules.lrNo(" ")).isNull();
        assertThat(DeliveryChallanRules.lrNo("x".repeat(30))).hasSize(30);
        assertThatThrownBy(() -> DeliveryChallanRules.lrNo("x".repeat(31))).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("SALES_CHALLAN_LR_INVALID"));
    }

    @Test
    void lrDateIsNotBeforeTheChallanDate() {
        LocalDate day = LocalDate.of(2026, 12, 21);
        DeliveryChallanRules.checkLrDate(null, day);
        DeliveryChallanRules.checkLrDate(day, day);
        DeliveryChallanRules.checkLrDate(day.plusDays(2), day);
        assertThatThrownBy(() -> DeliveryChallanRules.checkLrDate(day.minusDays(1), day)).isInstanceOfSatisfying(
                MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("SALES_CHALLAN_LR_DATE_INVALID"));
    }

    @Test
    void whoReceivedItIsRequired() {
        assertThat(DeliveryChallanRules.receivedBy("  Ravi ")).isEqualTo("Ravi");
        for (String bad : new String[] { null, "  ", "x".repeat(101) }) {
            assertThatThrownBy(() -> DeliveryChallanRules.receivedBy(bad)).isInstanceOfSatisfying(MarunthagamException.class,
                    e -> assertThat(e.code()).isEqualTo("SALES_CHALLAN_RECEIVED_BY_INVALID"));
        }
    }

    @Test
    void statusMachineOnlyMovesForward() {
        assertThat(DeliveryChallanStatus.values()).containsExactly(DeliveryChallanStatus.PACKED,
                DeliveryChallanStatus.DISPATCHED, DeliveryChallanStatus.DELIVERED, DeliveryChallanStatus.CANCELLED);
        assertThat(DeliveryChallanStatus.PACKED.canDispatch()).isTrue();
        assertThat(DeliveryChallanStatus.PACKED.canCancel()).isTrue();
        assertThat(DeliveryChallanStatus.PACKED.canDeliver()).isFalse();
        assertThat(DeliveryChallanStatus.DISPATCHED.canDeliver()).isTrue();
        assertThat(DeliveryChallanStatus.DISPATCHED.canUpdateLr()).isTrue();
        assertThat(DeliveryChallanStatus.DISPATCHED.canCancel()).isFalse();
        assertThat(DeliveryChallanStatus.DISPATCHED.canDispatch()).isFalse();
        for (DeliveryChallanStatus s : new DeliveryChallanStatus[] { DeliveryChallanStatus.DELIVERED, DeliveryChallanStatus.CANCELLED }) {
            assertThat(s.canDispatch() || s.canDeliver() || s.canCancel() || s.canUpdateLr()).isFalse();
        }
        assertThat(DeliveryChallanStatus.DISPATCHED.label()).isEqualTo("Dispatched");
    }
}
