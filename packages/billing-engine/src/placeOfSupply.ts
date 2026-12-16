/**
 * Intra- or inter-state supply, CALCULATIONS.md section 24 and RESEARCHED_ANSWERS R-54. TypeScript twin of the Java
 * `PlaceOfSupply`; both pass contracts/test-vectors/gst/place-of-supply.json.
 */
export type SupplyType = "INTRA_STATE" | "INTER_STATE";

const hasText = (s: string | undefined | null): s is string => s !== undefined && s !== null && s.trim() !== "";

/**
 * The state the goods are supplied to: the recipient's GSTIN state, else the recipient's state on record, else the
 * seller's own (a counter sale to a walk-in). The seller's own state is intra-state (CGST + SGST), anything else IGST.
 */
export function placeOfSupply(input: { branchState: string; gstin?: string; stateCode?: string }): { supplyState: string; supplyType: SupplyType } {
  const supplyState = hasText(input.gstin) && input.gstin.trim().length >= 2 ? input.gstin.trim().slice(0, 2) : hasText(input.stateCode) ? input.stateCode.trim() : input.branchState;
  return { supplyState, supplyType: supplyState === input.branchState ? "INTRA_STATE" : "INTER_STATE" };
}
