/**
 * Plans, licences and entitlements (docs/architecture/LICENSING.md). Built so far: the plan catalogue (LIC-01),
 * managed by MENO staff, and license activation by the business owner (LIC-03). Staff changes are logged through {@code platform::api}.
 */
@org.springframework.modulith.ApplicationModule(id = "subscription", allowedDependencies = { "platform::api", "audit::api" })
package com.setupsworks.meno.modules.subscription;
