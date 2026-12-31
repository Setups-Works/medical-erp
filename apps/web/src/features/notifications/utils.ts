import type { AlertRule } from "@marunthagam/api-client";
import { formatDate } from "@marunthagam/ui";

export type InboxFilter = "ALL" | "UNREAD";

export const FILTER_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "UNREAD", label: "Unread" },
] as const;

export const SEVERITY_LABEL: Record<string, string> = { INFO: "Info", WARNING: "Warning", CRITICAL: "Critical" };

/** Badge tint by severity; unknown values read as the quietest. */
export function severityTint(severity: string | undefined): "slate" | "amber" | "red" {
  if (severity === "CRITICAL") return "red";
  if (severity === "WARNING") return "amber";
  return "slate";
}

/** "30 days" / "24 hours" / "" for a rule with no number. Singular for 1. */
export function thresholdText(rule: Pick<AlertRule, "thresholdUnit" | "threshold">): string {
  if (!rule.thresholdUnit || rule.threshold == null) return "";
  const unit = rule.thresholdUnit.toLowerCase();
  return `${rule.threshold} ${rule.threshold === 1 ? unit.replace(/s$/, "") : unit}`;
}

/** The text a threshold field starts with. */
export const thresholdField = (rule: Pick<AlertRule, "threshold">): string => (rule.threshold == null ? "" : String(rule.threshold));

/** "06 Dec 2026": the day a notification arrived (the one date format, @marunthagam/ui formatDate). */
export const whenText = (iso: string | undefined): string => formatDate(iso);
