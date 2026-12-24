package com.setupsworks.marunthagam.modules.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sync.domain.Counter;
import com.setupsworks.marunthagam.modules.sync.domain.Device;
import com.setupsworks.marunthagam.modules.sync.domain.PosLineColumn;
import com.setupsworks.marunthagam.modules.sync.domain.PrinterProfile;

import org.junit.jupiter.api.Test;

/** Plain unit tests for the sync domain classes (no Spring, no database). */
class DeviceCounterTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID branch = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-06T10:00:00Z");

    @Test
    void retiringADeviceClearsItsCounter() {
        Device device = new Device(tenant, branch, "PC 1", null, now);
        UUID counter = UUID.randomUUID();
        device.assignCounter(counter, null, now);
        assertThat(device.getCounterId()).isEqualTo(counter);

        device.change("PC 1", Device.Status.ACTIVE, null, now);
        assertThat(device.getCounterId()).isEqualTo(counter); // renaming keeps the link

        device.change("PC 1", Device.Status.RETIRED, null, now);
        assertThat(device.getCounterId()).isNull();
    }

    @Test
    void newProfileAndCounterStartActiveWithTheGivenValues() {
        PrinterProfile profile = new PrinterProfile(tenant, branch, "Receipt", "A4", 2, true, null, now);
        assertThat(profile.isActive()).isTrue();
        assertThat(profile.getCopies()).isEqualTo(2);
        profile.change("Receipt 2", "A5", 1, false, false, null, now);
        assertThat(profile.getPaperSize()).isEqualTo("A5");
        assertThat(profile.isActive()).isFalse();

        Counter counter = new Counter(tenant, branch, "Counter 1", profile.getId(), true,
                PosLineColumn.allMask(), null, now);
        assertThat(counter.isActive()).isTrue();
        assertThat(counter.getPrinterProfileId()).isEqualTo(profile.getId());
        assertThat(PosLineColumn.fromMask(counter.getVisibleLineColumns()))
                .containsExactly(PosLineColumn.values());
        counter.change("Counter 1", null, false, 0, true, null, now);
        assertThat(counter.getPrinterProfileId()).isNull();
        assertThat(counter.isHasCashDrawer()).isFalse();
        assertThat(counter.getVisibleLineColumns()).isZero();
    }

    @Test
    void optionalColumnsRoundTripThroughTheCounterMask() {
        assertThat(PosLineColumn.fromMask(PosLineColumn.mask(
                java.util.List.of(PosLineColumn.MRP, PosLineColumn.GST))))
                        .containsExactly(PosLineColumn.MRP, PosLineColumn.GST);
        assertThat(PosLineColumn.mask(null)).isEqualTo(PosLineColumn.allMask());
    }

    @Test
    void duplicateOptionalColumnsAreRejected() {
        org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
                .isThrownBy(() -> PosLineColumn.mask(java.util.List.of(PosLineColumn.MRP, PosLineColumn.MRP)))
                .withMessage("Choose each optional POS column at most once.");
    }
}
