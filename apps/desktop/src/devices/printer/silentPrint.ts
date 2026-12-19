import { ipcMain, type BrowserWindow, type WebContents } from "electron";

/**
 * Silent printing for counter PCs (POS-10, DSK printing): the SPA asks, the main process prints the page without the
 * system dialog, on the default printer or on a printer the person named. The renderer can only ask for these three
 * things and only the app's own window may ask; the printer name is checked against the printers the system lists, so a
 * page can never reach a device it was not meant to. The page's own CSS (@page sizes, print-only rules) decides what lands
 * on paper, so the same bill prints on a 2-inch roll or on A4.
 */
export const PRINT_SILENT = "meno:print-silent";
export const PRINT_LIST = "meno:print-list";

export type SilentPrintRequest = { deviceName?: unknown; copies?: unknown };
export type SilentPrintOptions = { silent: true; printBackground: true; deviceName?: string; copies: number };

const MAX_COPIES = 5;

/** A request from the page turned into what Electron's print() takes, or null when the printer isn't one of the system's. */
export function sanitizePrint(request: SilentPrintRequest | undefined, printers: string[]): SilentPrintOptions | null {
  const copies = Number.isInteger(request?.copies) ? Math.min(Math.max(request!.copies as number, 1), MAX_COPIES) : 1;
  const name = request?.deviceName;
  if (name === undefined || name === null || name === "") return { silent: true, printBackground: true, copies };
  if (typeof name !== "string" || !printers.includes(name)) return null;
  return { silent: true, printBackground: true, deviceName: name, copies };
}

export function registerPrintHandlers(getWindow: () => BrowserWindow | null): void {
  const fromApp = (sender: WebContents) => getWindow()?.webContents === sender;
  const names = async (wc: WebContents) => (await wc.getPrintersAsync()).map((p) => p.name);

  ipcMain.handle(PRINT_LIST, async (e) => (fromApp(e.sender) ? await names(e.sender) : []));

  ipcMain.handle(PRINT_SILENT, async (e, request: SilentPrintRequest) => {
    if (!fromApp(e.sender)) return { ok: false, reason: "not-allowed" };
    const options = sanitizePrint(request, await names(e.sender));
    if (!options) return { ok: false, reason: "unknown-printer" };
    return await new Promise<{ ok: boolean; reason?: string }>((resolve) => {
      e.sender.print(options, (success, failureReason) => resolve(success ? { ok: true } : { ok: false, reason: failureReason || "failed" }));
    });
  });
}
