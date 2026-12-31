package com.setupsworks.marunthagam.modules.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The state machine's rules: who can be discarded, re-run, or is still being worked on. */
class ImportStatusTest {

    @Test
    void onlyJobsNobodyIsWorkingOnCanBeDiscardedAndNeverAfterCompleted() {
        assertThat(ImportStatus.values()).filteredOn(ImportStatus::canDiscard)
                .containsExactly(ImportStatus.UPLOADED, ImportStatus.VALIDATED, ImportStatus.FAILED);
    }

    @Test
    void aJobCanBeRunAgainOnceNothingIsRunningOnIt() {
        assertThat(ImportStatus.values()).filteredOn(ImportStatus::canRerun).containsExactly(ImportStatus.VALIDATED,
                ImportStatus.COMPLETED, ImportStatus.FAILED, ImportStatus.DISCARDED);
    }

    @Test
    void finishedAndInFlightDoNotOverlap() {
        for (ImportStatus s : ImportStatus.values()) {
            assertThat(s.isFinished() && ImportStatus.IN_FLIGHT.contains(s)).as(s.name()).isFalse();
        }
        assertThat(ImportStatus.values()).filteredOn(ImportStatus::isFinished)
                .containsExactly(ImportStatus.COMPLETED, ImportStatus.FAILED, ImportStatus.DISCARDED);
    }
}
