package com.setupsworks.marunthagam.modules.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The guards on the bundle limits (configuration, not code). */
class BundlePropertiesTest {

    @Test
    void acceptsSensibleLimits() {
        BundleProperties p = new BundleProperties(2, 20);
        assertThat(p.minComponents()).isEqualTo(2);
        assertThat(p.maxComponents()).isEqualTo(20);
        assertThat(new BundleProperties(1, 1).maxComponents()).isEqualTo(1);
    }

    @Test
    void refusesALowerMaximumThanMinimumOrNothingAtAll() {
        assertThatThrownBy(() -> new BundleProperties(3, 2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BundleProperties(0, 5)).isInstanceOf(IllegalArgumentException.class);
    }
}
