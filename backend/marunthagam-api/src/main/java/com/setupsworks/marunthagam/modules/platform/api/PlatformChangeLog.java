package com.setupsworks.marunthagam.modules.platform.api;

/** Writes one {@code platform_change} row for the signed-in staff member, in the caller's transaction. */
public interface PlatformChangeLog {

    /** {@code action} up to 40, {@code subject} up to 120, {@code summary} up to 300 characters. */
    void record(String action, String subject, String summary);
}
