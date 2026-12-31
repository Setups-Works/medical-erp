import { d } from "@marunthagam/billing-engine";

/** Geometry for the trend widget. The values stay the server's decimal strings; Number() only sizes the bars. */

export type TrendPoint = { label: string; value: string };

/**
 * Each point's bar height as a whole percent of the largest value. A value above zero is at least 2 so it can be seen;
 * zero, negative and unreadable values are 0.
 */
export function barHeights(values: readonly string[]): number[] {
  const numbers = values.map((v) => (Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v) : 0));
  const max = Math.max(0, ...numbers);
  return numbers.map((n) => (n === 0 ? 0 : Math.max(2, Math.round((n / max) * 100))));
}

/** Each amount's share of their total as a whole percent, for display beside the amount. All zero when there is no total. */
export function shares(amounts: readonly string[]): number[] {
  const total = amounts.reduce((sum, a) => sum.plus(d(a)), d("0"));
  return amounts.map((a) => (total.isZero() ? 0 : d(a).times(100).dividedBy(total).toDecimalPlaces(0).toNumber()));
}
