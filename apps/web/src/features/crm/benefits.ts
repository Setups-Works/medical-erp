/** Bill-discount arithmetic for member discounts and points, in whole paise and hundredths of a percent (no floating point). */
const hundredths = (value: string | undefined) => {
  const [whole = "0", fraction = ""] = (value || "0").split(".");
  return BigInt(whole || "0") * 100n + BigInt((fraction + "00").slice(0, 2));
};
const text = (h: bigint) => `${h / 100n}.${String(h % 100n).padStart(2, "0")}`;
const min = (a: bigint, b: bigint) => (a < b ? a : b);

/** The points that can go on a bill of this total, and the bill discount that gives them (on top of the member's). */
export function pointsDiscount(balance: number, pointValue: string | undefined, total: string, memberPct: string) {
  const value = hundredths(pointValue);
  const bill = hundredths(total);
  if (value <= 0n || bill <= 0n || balance <= 0) return null;
  const points = min(BigInt(balance), bill / value);
  if (points <= 0n) return null;
  const member = hundredths(memberPct);
  const pct = min(10_000n, member + (points * value * (10_000n - member)) / bill);
  return { points: Number(points), pct: text(pct) };
}

/** The points the discount actually used: the drop in the total, never more than were offered or fewer than the minimum. */
export function pointsUsed(offered: number, minimum: number, pointValue: string | undefined, before: string, after: string): number {
  const value = hundredths(pointValue);
  const drop = hundredths(before) - hundredths(after);
  if (value <= 0n || drop <= 0n) return 0;
  const used = Number((drop + value - 1n) / value);
  return Math.min(offered, Math.max(minimum, used));
}
