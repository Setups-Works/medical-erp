package com.setupsworks.marunthagam.modules.notification.api;

import java.util.List;

/**
 * A business's SMS through its own DLT registration (NTF-04): the sender header, entity id and a registered template per purpose. Works on the current tenant ({@code TenantContext}); no
 * permission check, the caller's module does that. Callers send after their transaction commits, so a failure never undoes business data.
 */
public interface TenantSms {

    /** True when the business has switched SMS on, has a header and entity id, Marunthagam has an SMS transport, and the purpose has a live template. */
    boolean ready(String purpose);

    /**
     * Renders the purpose's registered template with {@code values} (one per {@code {#var#}} placeholder, in order) and sends it. Never throws for a delivery problem: the result says
     * what happened and the page shows the last error.
     */
    Result send(String purpose, String toE164, List<String> values);

    /** {@code status} is SENT or FAILED; {@code error} is a short reason when FAILED. */
    record Result(String status, String error) {

        public boolean sent() {
            return "SENT".equals(status);
        }
    }
}
