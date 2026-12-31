package com.setupsworks.marunthagam.modules.platform.api;

import java.util.Map;

/**
 * Feature flags as the signed-in business sees them (PLT-39). Other modules ask this before switching a feature on
 * for a tenant; they never read the flag tables.
 */
public interface FeatureFlags {

    /** True when the flag is on for the current tenant; an unknown flag is off. */
    boolean enabled(String code);

    /** Every flag and whether it is on for the current tenant. */
    Map<String, Boolean> resolved();
}
