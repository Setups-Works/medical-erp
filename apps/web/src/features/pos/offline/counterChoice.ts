/** Which counter this computer billed at last, kept so the screen looks the same without a connection. Not sensitive. */
import type { PosLineColumn } from "@marunthagam/validation";

export type CounterChoice = { id: string; name: string; branchId: string; columns: PosLineColumn[]; hasCashDrawer: boolean };

const KEY = "meno.pos.counter";

export function rememberCounter(choice: CounterChoice): void {
  localStorage.setItem(KEY, JSON.stringify(choice));
}

export function rememberedCounter(branchId: string): CounterChoice | null {
  try {
    const kept = JSON.parse(localStorage.getItem(KEY) ?? "null") as CounterChoice | null;
    return kept?.branchId === branchId ? kept : null;
  } catch {
    return null;
  }
}
