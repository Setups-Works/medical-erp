/* Demo money is whole paise, never fractions of a rupee, so the sums on the page are exact. */

/** 1234550 → "₹12,345.50" (Indian grouping). */
export function rupees(paise: number, decimals = true): string {
  const sign = paise < 0 ? "−" : "";
  const abs = Math.abs(paise);
  const whole = String(Math.floor(abs / 100));
  const head = whole.slice(0, -3).replace(/\B(?=(\d{2})+$)/g, ",");
  const grouped = whole.length > 3 ? `${head},${whole.slice(-3)}` : whole;
  return `${sign}₹${grouped}${decimals ? `.${String(abs % 100).padStart(2, "0")}` : ""}`;
}

/** GST inside a GST-inclusive amount, rounded to the paisa. */
export function gstInside(inclusive: number, rate: number): number {
  return inclusive - Math.round((inclusive * 100) / (100 + rate));
}
