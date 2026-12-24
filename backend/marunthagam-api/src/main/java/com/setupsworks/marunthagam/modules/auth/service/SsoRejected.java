package com.setupsworks.marunthagam.modules.auth.service;

/** A sign-in the identity provider's answer did not earn. The code goes back to the sign-in page; the detail only to the log. */
class SsoRejected extends RuntimeException {

    private final String code;

    SsoRejected(String code, String detail) {
        super(detail);
        this.code = code;
    }

    String code() {
        return code;
    }
}
