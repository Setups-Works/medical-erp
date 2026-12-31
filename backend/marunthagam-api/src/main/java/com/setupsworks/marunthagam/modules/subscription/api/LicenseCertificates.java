package com.setupsworks.marunthagam.modules.subscription.api;

import java.util.Optional;
import java.util.UUID;

/** LIC-04: the signed statement of a business's plan, handed out at sign-in and sync. */
public interface LicenseCertificates {

    /** Empty when this server has no signing key or the business has no plan; never fails the caller. */
    Optional<String> forTenant(UUID tenantId);
}
