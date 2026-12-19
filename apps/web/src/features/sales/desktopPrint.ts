/**
 * Silent printing from the desktop shell (window.meno.print, apps/desktop). In a browser there is no bridge and the
 * browser's own print dialog is used; in the shell the bill goes straight to the counter printer, and if the shell says it
 * could not (no printer, printer off) the dialog opens so the bill is never lost.
 */
type MenoPrint = { silent?: (request?: { deviceName?: string; copies?: number }) => Promise<{ ok: boolean; reason?: string }> };

export const hasSilentPrint = (): boolean => typeof window !== "undefined" && typeof (window as unknown as { meno?: { print?: MenoPrint } }).meno?.print?.silent === "function";

/** Returns true when the bill went to the printer without a dialog. */
export async function printBill(): Promise<boolean> {
  const silent = (window as unknown as { meno?: { print?: MenoPrint } }).meno?.print?.silent;
  if (typeof silent === "function") {
    try {
      const result = await silent();
      if (result.ok) return true;
    } catch {
      // fall through to the dialog
    }
  }
  window.print();
  return false;
}
