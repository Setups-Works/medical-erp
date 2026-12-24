package com.setupsworks.marunthagam.modules.tenancy.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** The practice session lifecycle rules, without a database. */
class PracticeSessionTest {

    private static final Instant T0 = Instant.parse("2026-12-06T10:00:00Z");
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PRACTICE = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    @Test
    void aNewSessionIsActiveAndRemembersWhoStartedIt() {
        PracticeSession s = PracticeSession.start(TENANT, PRACTICE, USER, T0);
        assertThat(s.isActive()).isTrue();
        assertThat(s.getStatus()).isEqualTo(PracticeSession.Status.ACTIVE);
        assertThat(s.getTenantId()).isEqualTo(TENANT);
        assertThat(s.getStartedBy()).isEqualTo(USER);
        assertThat(s.getStartedAt()).isEqualTo(T0);
        assertThat(s.getEndedAt()).isNull();
        assertThat(s.getId()).isNotNull();
    }

    @Test
    void endingRecordsWhen() {
        PracticeSession s = PracticeSession.start(TENANT, PRACTICE, USER, T0);
        s.end(USER, T0.plusSeconds(60));
        assertThat(s.isActive()).isFalse();
        assertThat(s.getStatus()).isEqualTo(PracticeSession.Status.ENDED);
        assertThat(s.getEndedAt()).isEqualTo(T0.plusSeconds(60));
    }

    @Test
    void anEndedSessionCannotEndAgain() {
        PracticeSession s = PracticeSession.start(TENANT, PRACTICE, null, T0);
        s.end(null, T0);
        assertThatThrownBy(() -> s.end(null, T0)).isInstanceOf(IllegalStateException.class);
    }
}
