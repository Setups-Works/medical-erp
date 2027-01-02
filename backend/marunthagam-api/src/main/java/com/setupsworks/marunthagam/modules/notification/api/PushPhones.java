package com.setupsworks.marunthagam.modules.notification.api;

import java.util.UUID;

/** The phones that get a push, for the module that ends sessions. */
public interface PushPhones {

    /** The sign-in with this refresh-token family is over: its phone gets nothing more. Joins the caller's transaction. */
    void sessionEnded(UUID sessionId);
}
