import { d } from "@marunthagam/billing-engine";

/** Geometry for the trend widget. The values stay the server's decimal strings; Number() only sizes the bars. */

export type TrendPoint = { label: string; value: string };

export { barHeights } from "@marunthagam/ui/figures";

/** Each amount's share of their total as a whole percent, for display beside the amount. All zero when there is no total. */
export function shares(amounts: readonly string[]): number[] {
  const total = amounts.reduce((sum, a) => sum.plus(d(a)), d("0"));
  return amounts.map((a) => (total.isZero() ? 0 : d(a).times(100).dividedBy(total).toDecimalPlaces(0).toNumber()));
}
