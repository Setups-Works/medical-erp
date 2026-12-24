import type { Tint } from "@marunthagam/ui";

/** Words and colours for the statuses on /platform/privileged-access. Always written out, never colour alone. */
export const REQUEST_STATUS: Record<string, { label: string; tint: Tint }> = {
  PENDING: { label: "Waiting", tint: "amber" },
  APPROVED: { label: "Approved", tint: "green" },
  DENIED: { label: "Refused", tint: "red" },
  CANCELLED: { label: "Withdrawn", tint: "slate" },
  REVOKED: { label: "Ended early", tint: "slate" },
  USED: { label: "Used", tint: "blue" },
};

export const REQUEST_FILTER = [
  { value: "ANY", label: "Any" },
  { value: "PENDING", label: "Waiting" },
  { value: "APPROVED", label: "Approved" },
  { value: "DENIED", label: "Refused" },
  { value: "CANCELLED", label: "Withdrawn" },
];

/** The switches the API sends as settings (code → plain words). The numbers' units come from the API. */
export const SETTING_HELP: Record<string, string> = {
  mfa_required: "When on, staff must sign in with a hardware key. Register your own key first.",
  elevation_enforced: "When on, a gated action needs an approved elevation. Needs at least two staff.",
  two_person_enforced: "When on, a destructive action needs a second person's approval. Needs at least two staff.",
};
