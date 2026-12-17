import { isApiError } from "@meno/api-client";
import { formatCount, formatDateLong } from "@meno/ui";

/** Same words for every key problem, as the server answers (LICENSING.md section 9): nothing says why. */
export const KEY_NOT_ACTIVATED = "This license key could not be activated. Check it and try again, or contact support.";

export const EDITION_LABEL: Record<string, string> = { RETAIL: "Retail", WHOLESALE: "Wholesale", BOTH: "Retail and wholesale" };
export const editionLabel = (edition: string | undefined) => EDITION_LABEL[edition ?? ""] ?? edition ?? "";

type Limits = { maxUsers?: number | null; maxBranches?: number | null; maxDevices?: number | null; maxInvoicesPerMonth?: number | null } | undefined;

const plural = (n: number, one: string, many: string) => `${formatCount(n)} ${n === 1 ? one : many}`;

/** What the plan allows, in words. A missing limit means no limit. */
export function limitLines(limits: Limits): { label: string; text: string }[] {
  const row = (label: string, n: number | null | undefined, one: string, many: string) => ({ label, text: n == null ? "No limit" : `Up to ${plural(n, one, many)}` });
  return [
    row("People", limits?.maxUsers, "person", "people"),
    row("Branches", limits?.maxBranches, "branch", "branches"),
    row("Devices", limits?.maxDevices, "device", "devices"),
    row("Bills a month", limits?.maxInvoicesPerMonth, "bill", "bills"),
  ];
}

export const validUntilText = (validUntil: string | undefined) => (validUntil ? formatDateLong(validUntil) : "");

/** "5 minutes", "1 minute": whole minutes, rounded up. */
export function waitText(seconds: number): string {
  const minutes = Math.max(1, Math.ceil(seconds / 60));
  return minutes === 1 ? "1 minute" : `${minutes} minutes`;
}

/** Seconds to wait from a 429: our own answer says so in `retryAfterSeconds`; the per-IP guard has none. */
export function retryAfterSeconds(error: unknown): number | undefined {
  if (!isApiError(error) || error.status !== 429) return undefined;
  const n = error.problem.retryAfterSeconds;
  return typeof n === "number" && n > 0 ? n : undefined;
}
