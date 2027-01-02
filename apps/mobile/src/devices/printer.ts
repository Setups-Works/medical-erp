import type { SalesPrintView } from "@marunthagam/api-client";
import type { ReceiptLine } from "@marunthagam/ui/receipt";
import { printerStore } from "@/api/secureStore";

/** How to reach a Bluetooth receipt printer: ids, pace and paper widths are the server's settings, never ours (ADR-0031). */
export type PrinterConfig = NonNullable<SalesPrintView["bluetoothPrinter"]>;

/** A bill as lines of plain text, from `receiptLines` in `@marunthagam/ui/receipt`: the web prints the same ones. */
export type Receipt = { lines: ReceiptLine[]; columns: number };

/**
 * Anything that prints a receipt. `open` first: a printer that is off is found out before the server counts the copy.
 * Two of them: `bluetoothPrinter` and `phonePrinter`.
 */
export interface Printer {
  name: string;
  open(): Promise<void>;
  /** False when the person closed the phone's print dialog, so nothing was printed. */
  print(receipt: Receipt): Promise<boolean>;
  close(): Promise<void>;
}

/** Words for the person. `settings`: only the phone's own settings can solve it. */
export class PrinterProblem extends Error {
  constructor(
    message: string,
    readonly settings = false,
  ) {
    super(message);
  }
}

export type KnownPrinter = { id: string; name: string };

/** The receipt printer used last on this phone. It belongs to the counter, so it stays when somebody else signs in. */
export const lastPrinter = {
  async read(): Promise<KnownPrinter | null> {
    try {
      const kept = JSON.parse((await printerStore.read()) ?? "null") as Partial<KnownPrinter> | null;
      return kept?.id && kept.name ? { id: kept.id, name: kept.name } : null;
    } catch {
      return null;
    }
  },
  /** Not kept: the next print asks again. */
  keep: (p: KnownPrinter) => printerStore.write(JSON.stringify({ id: p.id, name: p.name })).catch(() => undefined),
  forget: () => printerStore.remove().catch(() => undefined),
};
