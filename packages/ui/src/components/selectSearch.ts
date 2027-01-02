import { translate } from "../i18n/translate";

const fold = (text: string) => text.toLowerCase().trim().replace(/\s+/g, " ");

/** The options that hold what was typed, in the words on the screen or in English. Order stays as the screen gave it. */
export function matchOptions<T extends { label: string; description?: string }>(options: readonly T[], typed: string): readonly T[] {
  const needle = fold(typed);
  if (!needle) return options;
  return options.filter((o) => [o.label, translate(o.label), o.description ?? ""].some((t) => fold(t).includes(needle)));
}

/** The next option that can be chosen from `at`, going round at the ends; -1 when there is none. */
export function stepOption(options: readonly { disabled?: boolean }[], at: number, step: 1 | -1): number {
  const n = options.length;
  for (let i = 1; i <= n; i++) {
    const next = (((at < 0 && step === -1 ? 0 : at) + step * i) % n + n) % n;
    if (!options[next]?.disabled) return next;
  }
  return -1;
}
