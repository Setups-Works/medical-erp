package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.setupsworks.marunthagam.modules.identity.service.TrainingProperties;

import org.junit.jupiter.api.Test;

class TrainingPropertiesTest {

    @Test
    void roundsUpTheNumberOfRightAnswersNeeded() {
        TrainingProperties p = new TrainingProperties(75);
        assertThat(p.needed(3)).isEqualTo(3);
        assertThat(p.needed(4)).isEqualTo(3);
        assertThat(p.needed(1)).isEqualTo(1);
        assertThat(new TrainingProperties(100).needed(4)).isEqualTo(4);
        assertThatThrownBy(() -> new TrainingProperties(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
