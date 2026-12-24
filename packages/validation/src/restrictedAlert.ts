/**
 * Restricted medicine alerts (/compliance/alerts, CMP-09): the filters of the list. Mirrors the query rules of
 * RestrictedAlertController / RestrictedAlertService in marunthagam-api (search of 2 or more characters, a schedule code from
 * the pharmacy's schedule list, "only banned or recalled"). Which schedule codes exist is the API's answer
 * (/restricted-alerts/options): nothing about the schedules is listed here (rule 13).
 */
import { z } from "zod";

export const RESTRICTED_ALERT_MIN_SEARCH = 2;
export const RESTRICTED_ALERT_SEARCH_MAX = 100;

export const RESTRICTED_ALERT_MESSAGES = {
  searchShort: `Type at least ${RESTRICTED_ALERT_MIN_SEARCH} characters to search.`,
  searchLong: `Keep the search under ${RESTRICTED_ALERT_SEARCH_MAX} characters.`,
  schedule: "Choose a drug schedule from the list.",
} as const;

/** The filter row of the page. `schedule` "" = every schedule. */
export const restrictedAlertFilter = z.object({
  q: z
    .string()
    .transform((v) => v.trim().replace(/\s+/g, " "))
    .pipe(
      z
        .string()
        .max(RESTRICTED_ALERT_SEARCH_MAX, RESTRICTED_ALERT_MESSAGES.searchLong)
        .refine((v) => v === "" || v.length >= RESTRICTED_ALERT_MIN_SEARCH, RESTRICTED_ALERT_MESSAGES.searchShort),
    ),
  schedule: z.string().regex(/^[A-Za-z0-9]{0,20}$/, RESTRICTED_ALERT_MESSAGES.schedule),
  onlyBanned: z.boolean(),
});
export type RestrictedAlertFilter = z.input<typeof restrictedAlertFilter>;
export type RestrictedAlertFilterValues = z.output<typeof restrictedAlertFilter>;
