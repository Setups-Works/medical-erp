package com.setupsworks.marunthagam.modules.identity.api;

import java.util.UUID;

/** The account a person uses inside a practice company (AUT-12). It has no password and gets no mail. */
public interface PracticeAccounts {

    /**
     * The person's own account in the practice company their business has open, made the first time, as its owner so
     * every screen can be tried; 409 {@code PRACTICE_NOT_ACTIVE} when practice isn't on.
     * Call outside a transaction, inside {@code TenantContext.callAsSystem}: the practice company is another tenant.
     */
    LoginAccount enter(UUID realUserId, UUID realTenantId);
}
