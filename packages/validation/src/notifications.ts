/**
 * Alert rules (NTF-05). Mirrors AlertRuleController / AlertRuleService in marunthagam-api and the `alert_rule` table: a rule is
 * on or off and, when it has a unit (days or hours), a whole-number threshold inside the range GET /api/v1/alert-rules
 * sends for it. The range is data (alert_rule_type), never a number in the screen. The API checks it again
 * (400 NOTIFICATION_RULE_THRESHOLD_*).
 */
import { z } from "zod";

/** What the form needs to know about one rule, straight from the API. */
export type AlertRuleLimits = { thresholdUnit?: string | null; minValue?: number | null; maxValue?: number | null };

/** "Enter a number from 1 to 365." / "Enter how many days." — same wording as the API. */
export function alertThresholdMessage(rule: AlertRuleLimits): string {
  return `Enter a number from ${rule.minValue ?? 0} to ${rule.maxValue ?? 0}.`;
}

/**
 * The threshold as typed. A rule without a unit has no field. With one it must be a whole number from min to max.
 * Output is the number to send, or null for a rule without a threshold.
 */
export function alertThreshold(rule: AlertRuleLimits): z.ZodType<number | null, z.ZodTypeDef, string> {
  if (!rule.thresholdUnit) return z.string().trim().max(0, "This rule has no number to set.").transform(() => null);
  const min = rule.minValue ?? 0;
  const max = rule.maxValue ?? 0;
  return z
    .string()
    .trim()
    .min(1, `Enter how many ${rule.thresholdUnit.toLowerCase()}.`)
    .refine((v) => /^\d{1,9}$/.test(v) && Number(v) >= min && Number(v) <= max, alertThresholdMessage(rule))
    .transform((v) => Number(v));
}
