/** Medicine onboarding from a bill (MKT-09): what leaves for the AI, and how its answer fills the Add medicine form. Pure. */
import type { ItemProposal } from "@marunthagam/api-client";
import type { ItemAddForm } from "@marunthagam/validation";
import { emptyAddForm } from "@/features/catalog/addUtils";

/** Columns that never go to the AI: the bill decides these, not a guess. */
const KEPT_HERE = ["batchNo", "expiry", "qty", "freeQty", "rate", "mrp", "discountPct", "invoiceNo", "invoiceDate"];
const MAX_CELLS = 30;
const MAX_CELL = 200;

export type OnboardLine = { row: number; cells: string[] };

/** The headings and one row per code that may be sent, without the columns chosen as batch, expiry, quantity, price or invoice. */
export function linesForAi(table: string[][], columns: Record<string, string>, rows: readonly number[]): { headings: string[]; lines: OnboardLine[] } {
  const kept = new Set(KEPT_HERE.map((f) => columns[f]).filter(Boolean));
  const headers = table[0] ?? [];
  const at = headers.flatMap((h, i) => (kept.has(h) ? [] : [i])).slice(0, MAX_CELLS);
  const cut = (cells: string[] | undefined) => at.map((i) => (cells?.[i] ?? "").slice(0, MAX_CELL));
  // Row numbers are the file's lines: the header is row 1.
  return { headings: cut(headers), lines: rows.map((row) => ({ row, cells: cut(table[row - 1]) })).filter((l) => l.cells.some((c) => c.trim() !== "")) };
}

export function chunks<T>(list: readonly T[], size: number): T[][] {
  const out: T[][] = [];
  for (let i = 0; i < list.length; i += Math.max(1, size)) out.push(list.slice(i, i + Math.max(1, size)));
  return out;
}

/** The form fields a proposal fills. Schedule and prescription are never among them: the person decides those. */
const FILLS = { name: "name", brand: "brand", composition: "composition", dosageForm: "dosageForm", manufacturer: "manufacturerName", packLabel: "packLabel", packQuantity: "packQuantity", hsnCode: "hsnCode" } as const;
export type FilledField = (typeof FILLS)[keyof typeof FILLS];

/** The Add medicine form for a bill line, from the AI's proposal when there is one, else only the printed name. */
export function proposalToForm(printedName: string, p: ItemProposal | undefined): { values: ItemAddForm; guessed: FilledField[] } {
  const values: ItemAddForm = { ...emptyAddForm, name: printedName.trim().slice(0, 200) };
  const guessed: FilledField[] = [];
  for (const [from, to] of Object.entries(FILLS) as [keyof typeof FILLS, FilledField][]) {
    const value = p?.[from];
    if (!value) continue;
    values[to] = value;
    if (p?.guessed?.includes(from)) guessed.push(to);
  }
  return { values, guessed };
}
