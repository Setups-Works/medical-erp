/**
 * Bytes for the counter's cash drawer and customer pole display (POS-13). Drawer: ESC/POS `ESC p m t1 t2`, sent through
 * the receipt printer the drawer is plugged into. Display: the ESC/POS VFD subset every common pole display accepts
 * (initialise, clear, two lines of fixed width).
 */

const ESC = 0x1b;

/** `pin` 2 or 5 of the drawer connector; on and off times are sent in units of 2 ms. */
export function drawerKick(pin: 2 | 5, onMs: number, offMs: number): Buffer {
  const units = (ms: number) => Math.min(255, Math.max(1, Math.round(ms / 2)));
  return Buffer.from([ESC, 0x70, pin === 5 ? 1 : 0, units(onMs), units(offMs)]);
}

/** A line cut or padded to the display's width, in the characters every display has. */
export function displayLine(text: string, columns: number): string {
  return text.replaceAll("₹", "Rs ").replace(/[^\x20-\x7e]/g, "?").slice(0, columns).padEnd(columns, " ");
}

export function displayFrame(first: string, second: string, columns: number): Buffer {
  return Buffer.concat([Buffer.from([ESC, 0x40, 0x0c]), Buffer.from(displayLine(first, columns) + displayLine(second, columns), "ascii")]);
}
