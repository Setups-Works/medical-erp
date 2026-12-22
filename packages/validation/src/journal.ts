/**
 * Journal, contra, receipt and payment vouchers (ACX-01): mirrors JournalService. Lines are Dr / Cr amounts (above 0, up to 2 decimals) with total Dr = total Cr; the
 * narration is 1 to 200 characters, the reference up to 60. Per kind: a journal uses no cash or bank ledger; a contra is one Dr and one Cr, both cash or bank; a receipt
 * debits cash or bank and credits other ledgers; a payment credits cash or bank and debits other ledgers.
 */
import { z } from "zod";

export const JOURNAL_KINDS = ["JOURNAL", "CONTRA", "RECEIPT", "PAYMENT"] as const;
export type JournalKind = (typeof JOURNAL_KINDS)[number];
export const JOURNAL_AMOUNT_PATTERN = /^\d{1,13}(\.\d{1,2})?$/;

export const journalForm = z.object({
  kind: z.enum(JOURNAL_KINDS),
  date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose the date."),
  narration: z.string().trim().min(1, "Write a narration.").max(200, "Use up to 200 characters."),
  reference: z.string().trim().max(60, "Use up to 60 characters."),
  lines: z.array(z.object({ ledgerId: z.string(), side: z.enum(["DR", "CR"]), amount: z.string().trim() })).min(2, "Add at least two lines."),
});
export type JournalForm = z.input<typeof journalForm>;

const cents = (v: string) => { const [r = "0", p = ""] = v.split("."); return BigInt(r) * 100n + BigInt((p + "00").slice(0, 2)); };

export type JournalLineDraft = { ledgerId: string; side: "DR" | "CR"; amount: string };

/** Total debits and credits in paise of the lines with a valid amount. */
export function journalTotals(lines: JournalLineDraft[]): { dr: bigint; cr: bigint } {
  let dr = 0n;
  let cr = 0n;
  for (const l of lines) {
    if (!JOURNAL_AMOUNT_PATTERN.test(l.amount) || Number(l.amount) <= 0) continue;
    if (l.side === "DR") dr += cents(l.amount);
    else cr += cents(l.amount);
  }
  return { dr, cr };
}

/** The first problem with the lines for a kind, given which ledger ids are cash or bank; one message, or undefined when they are fine. */
export function journalLinesProblem(kind: JournalKind, lines: JournalLineDraft[], money: Set<string>): string | undefined {
  if (lines.some((l) => !l.ledgerId)) return "Choose a ledger on every line.";
  if (lines.some((l) => !JOURNAL_AMOUNT_PATTERN.test(l.amount) || Number(l.amount) <= 0)) return "Enter an amount above 0, up to 2 decimals, on every line.";
  const dr = lines.filter((l) => l.side === "DR");
  const cr = lines.filter((l) => l.side === "CR");
  if (dr.length === 0 || cr.length === 0) return "A voucher needs at least one debit and one credit.";
  const t = journalTotals(lines);
  if (t.dr !== t.cr) return "Debits and credits must be equal.";
  const drIds = new Set(dr.map((l) => l.ledgerId));
  if (cr.some((l) => drIds.has(l.ledgerId))) return "A ledger can't be on both sides.";
  const drMoney = dr.filter((l) => money.has(l.ledgerId)).length;
  const crMoney = cr.filter((l) => money.has(l.ledgerId)).length;
  if (kind === "JOURNAL" && drMoney + crMoney > 0) return "A journal doesn't touch cash or bank ledgers. Use a contra, receipt or payment voucher.";
  if (kind === "CONTRA" && (dr.length !== 1 || cr.length !== 1 || drMoney !== 1 || crMoney !== 1)) return "A contra moves money between two cash or bank ledgers: one debit and one credit.";
  if (kind === "RECEIPT" && (drMoney !== dr.length || crMoney > 0)) return "A receipt voucher debits cash or bank ledgers and credits other ledgers.";
  if (kind === "PAYMENT" && (crMoney !== cr.length || drMoney > 0)) return "A payment voucher credits cash or bank ledgers and debits other ledgers.";
  return undefined;
}

export const narrationTemplateForm = z.object({
  kind: z.string(),
  name: z.string().trim().min(1, "Enter a name.").max(60, "Use up to 60 characters."),
  text: z.string().trim().min(1, "Write the narration.").max(200, "Use up to 200 characters."),
});
export type NarrationTemplateForm = z.input<typeof narrationTemplateForm>;
