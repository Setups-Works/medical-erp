/**
 * Plans, licences and entitlements (docs/architecture/LICENSING.md). Built so far: the plan catalogue (LIC-01),
 * managed by Marunthagam staff, license activation by the business owner (LIC-03)
 * and the staff license console (LIC-02, LIC-08), with its GST invoices (LIC-11). Staff changes are logged through {@code platform::api}.
 */
@org.springframework.modulith.ApplicationModule(id = "subscription", allowedDependencies = { "platform::api", "audit::api", "notification::api" })
package com.setupsworks.marunthagam.modules.subscription;
