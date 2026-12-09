import { monthStart } from "./validationUtils";

export { monthStart };

/** The shape of the options the filters need (the generated type has optional fields). */
type BranchLike = { id?: string; companyId?: string };

/** The default window: the first day of this month to today, so the report opens on the month so far. */
export function defaultRange(today: string): { from: string; to: string } {
  return { from: monthStart(today), to: today };
}

/** Branches to offer: every branch, or only the chosen company's. */
export function branchesFor<T extends BranchLike>(branches: readonly T[], companyId: string): T[] {
  return companyId ? branches.filter((b) => b.companyId === companyId) : [...branches];
}

/** A branch that no longer fits the chosen company must not stay selected. */
export function branchStillValid(branches: readonly BranchLike[], companyId: string, branchId: string): boolean {
  return !branchId || branchesFor(branches, companyId).some((b) => b.id === branchId);
}

/** The API's range / window / company / branch answers are about the filters, never a reason to hide the screen. */
export function isHsnFilterProblem(code: string | undefined): boolean {
  return code === "TAX_HSN_SUMMARY_RANGE_INVALID" || code === "TAX_HSN_SUMMARY_WINDOW_TOO_LONG" || code === "TAX_HSN_SUMMARY_COMPANY_NOT_FOUND" || code === "TAX_HSN_SUMMARY_BRANCH_NOT_FOUND";
}

/** "1 line has no HSN" / "3 lines have no HSN", for the callout above the table. */
export function missingHsnMessage(lines: number): string {
  return `${lines} ${lines === 1 ? "line has" : "lines have"} no HSN. Add it on the medicine.`;
}

/** "Unit" cell: the unit's code, or a dash for a medicine with no unit. */
export function unitText(code: string | null | undefined): string {
  return code && code.trim() ? code : "—";
}

/** "16.0000" -> "16", "2.5000" -> "2.5": string work only, a quantity is never turned into a JS number. */
export function qtyText(qty: string | null | undefined): string {
  if (!qty) return "";
  return /^-?\d+\.\d+$/.test(qty) ? qty.replace(/0+$/, "").replace(/\.$/, "") : qty;
}
