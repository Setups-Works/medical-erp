package com.setupsworks.marunthagam.modules.compliance.domain;

import java.util.List;

/**
 * What the counter will warn about for a restricted medicine (CMP-09), worked out only from what the pharmacy
 * recorded: the schedule's rule in Drug classification and the medicine's own prescription flag. Nothing statutory is
 * stored here: an unrecorded choice is {@link Status#NOT_CONFIRMED}, never a default yes or no. Builder's choices,
 * Prakalya to confirm: a medicine whose own prescription flag is on needs a prescription whatever its schedule rule
 * says (the stricter statement wins); every other step comes from the schedule rule alone.
 */
public final class RestrictedAlertRules {

    public static final String PRESCRIPTION_REQUIRED = "PRESCRIPTION_REQUIRED";
    public static final String REGISTER_REQUIRED = "REGISTER_REQUIRED";
    public static final String RETENTION = "RETENTION";

    private RestrictedAlertRules() {
    }

    public enum Status {
        REQUIRED, NOT_REQUIRED, NOT_CONFIRMED
    }

    /** What the pharmacy recorded for a schedule; null = not confirmed. {@code years} only on the retention warning. */
    public record Recorded(Boolean rxRequired, Boolean registerRequired, Integer retentionYears) {
        public static final Recorded NOTHING = new Recorded(null, null, null);
    }

    public record Warning(String key, Status status, Integer years, String text) {
    }

    /** The three warnings, always in this order. {@code recorded} null = the schedule has no rule row. */
    public static List<Warning> warnings(Boolean itemRxRequired, Recorded recorded) {
        Recorded r = recorded == null ? Recorded.NOTHING : recorded;
        return List.of(prescription(itemRxRequired, r.rxRequired()), register(r.registerRequired()),
                retention(r.retentionYears()));
    }

    public static boolean anyNotConfirmed(List<Warning> warnings) {
        return warnings.stream().anyMatch(w -> w.status() == Status.NOT_CONFIRMED);
    }

    private static Warning prescription(Boolean itemFlag, Boolean rule) {
        if (Boolean.TRUE.equals(itemFlag) || Boolean.TRUE.equals(rule)) {
            return new Warning(PRESCRIPTION_REQUIRED, Status.REQUIRED, null, "A prescription is required.");
        }
        if (Boolean.FALSE.equals(rule)) {
            return new Warning(PRESCRIPTION_REQUIRED, Status.NOT_REQUIRED, null, "No prescription is needed.");
        }
        return new Warning(PRESCRIPTION_REQUIRED, Status.NOT_CONFIRMED, null,
                "Not confirmed yet: whether a prescription is needed is not recorded in Drug classification.");
    }

    private static Warning register(Boolean rule) {
        if (rule == null) {
            return new Warning(REGISTER_REQUIRED, Status.NOT_CONFIRMED, null,
                    "Not confirmed yet: whether a register entry is needed is not recorded in Drug classification.");
        }
        return rule ? new Warning(REGISTER_REQUIRED, Status.REQUIRED, null, "The sale must be entered in the register.")
                : new Warning(REGISTER_REQUIRED, Status.NOT_REQUIRED, null, "No register entry is needed.");
    }

    private static Warning retention(Integer years) {
        if (years == null) {
            return new Warning(RETENTION, Status.NOT_CONFIRMED, null,
                    "Not confirmed yet: how long to keep the records is not recorded in Drug classification.");
        }
        if (years == 0) {
            return new Warning(RETENTION, Status.NOT_REQUIRED, 0, "No retention period is recorded (0 years).");
        }
        return new Warning(RETENTION, Status.REQUIRED, years,
                "Keep the records for " + years + (years == 1 ? " year." : " years."));
    }
}
