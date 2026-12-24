package com.setupsworks.marunthagam.modules.audit.api;

/**
 * What was done. Stored by name in {@code audit_log.action} (CHECK: upper snake case); the label is what the Audit
 * report shows. Add a value here when a module audits something new; never rename one (old rows keep the name).
 */
public enum AuditAction {
    SIGN_IN("Signed in"),
    SIGN_OUT_ALL("Signed out everywhere"),
    PASSWORD_RESET("Reset password"),
    CREATE("Created"),
    UPDATE("Changed"),
    ARCHIVE("Archived"),
    DEACTIVATE("Deactivated"),
    REACTIVATE("Reactivated"),
    INVITE("Invited"),
    RESEND("Resent"),
    REVOKE("Revoked"),
    ACCEPT("Accepted"),
    GRANT("Granted"),
    RESET("Reset to defaults"),
    SKIP("Skipped"),
    GO_LIVE("Went live"),
    APPROVE("Approved"),
    DISCARD("Discarded"),
    REJECT("Rejected"),
    CANCEL("Cancelled"),
    MERGE("Merged"),
    EXPORT("Downloaded"),
    ACTIVATE("Activated"),
    POST("Posted"),
    PRINT("Printed"),
    CLEAR("Marked cleared"),
    REVERSE("Reversed"),
    SEND("Sent"),
    DELETE("Removed");

    private final String label;

    AuditAction(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
