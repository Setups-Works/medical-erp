/**
 * Marunthagam staff realm and shared reference data (ADR-0020, PLT-22). Not tenant-owned: platform staff sign in here and
 * manage lists every tenant reads (PIN codes, IFSC); codes missing from a list are asked of the online directories
 * through {@code integrations::api} (ADR-0021, ADR-0027), set-up reminders go out through {@code notification::api} (PLT-28). Other modules use {@code platform::api} only.
 */
@org.springframework.modulith.ApplicationModule(id = "platform", allowedDependencies = { "integrations::api", "notification::api" })
package com.setupsworks.marunthagam.modules.platform;
