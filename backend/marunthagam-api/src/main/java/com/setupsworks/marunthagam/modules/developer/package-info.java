/**
 * The public API for other programs (ADM-12, INT-05, INT-16): keys, the token endpoint, what a key may open, and webhooks. The
 * calls themselves go to the ordinary endpoints of the other modules; {@code security.ApiClientFilter} lets a key's token
 * through only to the paths of its scopes. Nothing depends on this module.
 */
@org.springframework.modulith.ApplicationModule(id = "developer", allowedDependencies = { "audit::api", "payment::api", "purchase::api",
        "sales::api" })
package com.setupsworks.marunthagam.modules.developer;
