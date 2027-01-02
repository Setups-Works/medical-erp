/** How a dashboard says a figure, on the web and in the phone app. The figures stay the server's decimal text. */

/**
 * "+12.0% vs yesterday". `change` is the server's text; only its sign is read here. `unit` is " pts" when the figure itself is a percent.
 * Undefined when there is nothing to compare with.
 */
export function changeText(change: string | null | undefined, versus: string, unit = "%"): { text: string; tone: "ok" | "crit" | "muted" } | undefined {
  if (change == null) return undefined;
  const down = change.startsWith("-");
  const size = change.replace(/^-/, "");
  const flat = /^0(\.0+)?$/.test(size);
  return { text: `${flat ? "" : down ? "−" : "+"}${size}${unit} ${versus}`, tone: flat ? "muted" : down ? "crit" : "ok" };
}

/**
 * Each bar's height as a whole percent of the largest value. A value above zero is at least 2 so it can be seen; zero, negative and
 * unreadable values are 0. Number() only sizes the bars.
 */
export function barHeights(values: readonly string[]): number[] {
  const numbers = values.map((v) => (Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v) : 0));
  const max = Math.max(0, ...numbers);
  return numbers.map((n) => (n === 0 ? 0 : Math.max(2, Math.round((n / max) * 100))));
}
