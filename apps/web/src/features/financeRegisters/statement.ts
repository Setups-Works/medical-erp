export type StatementLine = { row: number; date: string; paise: bigint; description: string };
export type BookEntry = { id?: string; date?: string; receipt?: string | null; payment?: string | null };
export type Match = { line: StatementLine; entryId: string };

/** Money as whole paise, so matching never goes through a float. Null when it is not an amount. */
export function paise(value: string): bigint | null {
  const m = /^(-?)(\d{1,13})(?:\.(\d{1,4}))?$/.exec(value.replaceAll(",", "").trim());
  if (!m) return null;
  const fraction = (m[3] ?? "").padEnd(4, "0");
  if (fraction.slice(2) !== "00") return null;
  const amount = BigInt(m[2] ?? "0") * 100n + BigInt(fraction.slice(0, 2));
  return m[1] ? -amount : amount;
}

function isoDate(value: string): string | null {
  const v = value.trim();
  const local = /^(\d{2})[-/](\d{2})[-/](\d{4})$/.exec(v);
  const iso = local ? `${local[3]}-${local[2]}-${local[1]}` : v;
  return /^\d{4}-\d{2}-\d{2}$/.test(iso) && !Number.isNaN(Date.parse(iso)) && new Date(iso).toISOString().startsWith(iso) ? iso : null;
}

/** Lines of `date,amount,description`; money in is positive, money out negative. A header row is skipped. */
export function parseStatement(text: string): { lines: StatementLine[]; bad: number[] } {
  const lines: StatementLine[] = [];
  const bad: number[] = [];
  text.split(/\r?\n/).forEach((raw, index) => {
    if (!raw.trim()) return;
    const cells = (raw.match(/("(?:[^"]|"")*"|[^,]*)(,|$)/g) ?? []).map((c) => c.replace(/,$/, "").trim().replace(/^"|"$/g, "").replaceAll('""', '"'));
    const date = isoDate(cells[0] ?? "");
    const amount = paise(cells[1] ?? "");
    if (date && amount !== null && amount !== 0n) lines.push({ row: index + 1, date, paise: amount, description: cells[2] ?? "" });
    else if (index > 0 || date) bad.push(index + 1);
  });
  return { lines, bad };
}

/** Each statement line takes the closest earlier book entry of the same amount and direction, within 30 days; an entry is used once. */
export function matchStatement(lines: StatementLine[], entries: BookEntry[]): { matches: Match[]; unmatched: StatementLine[] } {
  const used = new Set<string>();
  const matches: Match[] = [];
  const unmatched: StatementLine[] = [];
  const signed = (e: BookEntry) => (e.receipt && (paise(e.receipt) ?? 0n) !== 0n ? paise(e.receipt) : -(paise(e.payment ?? "") ?? 0n));
  for (const line of lines) {
    const found = entries
      .filter((e) => e.id && e.date && !used.has(e.id) && signed(e) === line.paise && e.date <= line.date && Date.parse(line.date) - Date.parse(e.date) <= 30 * 86_400_000)
      .sort((a, b) => (b.date ?? "").localeCompare(a.date ?? ""))[0];
    if (found?.id) {
      used.add(found.id);
      matches.push({ line, entryId: found.id });
    } else unmatched.push(line);
  }
  return { matches, unmatched };
}
