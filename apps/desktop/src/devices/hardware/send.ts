import { execFile } from "node:child_process";
import { writeFile, unlink } from "node:fs/promises";
import { connect } from "node:net";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { randomUUID } from "node:crypto";

/** Raw bytes to a device: a network printer's port, a serial port, or a printer the operating system knows. */

const TIMEOUT_MS = 3000;

export function sendNetwork(host: string, port: number, bytes: Buffer, idleMs = TIMEOUT_MS): Promise<void> {
  return new Promise((resolve, reject) => {
    const socket = connect({ host, port });
    const fail = (e: Error) => {
      socket.destroy();
      reject(e);
    };
    socket.setTimeout(idleMs, () => fail(new Error("timeout")));
    socket.once("error", fail);
    socket.once("connect", () => socket.end(bytes, () => resolve()));
  });
}

/** `r+` so a mistyped path never creates a file. */
export const sendSerial = (path: string, bytes: Buffer): Promise<void> => writeFile(path, bytes, { flag: "r+" });

const run = (file: string, args: string[]) =>
  new Promise<void>((resolve, reject) => {
    execFile(file, args, { timeout: TIMEOUT_MS }, (error) => (error ? reject(error) : resolve()));
  });

/** macOS / Linux: CUPS raw. Windows: copy to the printer's share (the printer must be shared under its own name). */
export async function sendSystemPrinter(printer: string, bytes: Buffer, platform: NodeJS.Platform = process.platform): Promise<void> {
  const file = join(tmpdir(), `meno-raw-${randomUUID()}.bin`);
  await writeFile(file, bytes, { mode: 0o600 });
  try {
    if (platform === "win32") {
      if (/["%&|<>^\\/]/.test(printer)) throw new Error("unsupported printer name");
      await run("cmd.exe", ["/d", "/c", "copy", "/b", file, `\\\\localhost\\${printer}`]);
    } else {
      await run("lp", ["-d", printer, "-o", "raw", file]);
    }
  } finally {
    await unlink(file).catch(() => undefined);
  }
}
