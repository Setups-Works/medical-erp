import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";

/** The OS keystore as Electron's safeStorage gives it (injected, so the vault is testable without Electron). */
export type Keystore = { isEncryptionAvailable(): boolean; encryptString(plain: string): Buffer; decryptString(data: Buffer): string };

/** What this computer remembers about its registration (DSK-05). Nothing secret beyond the id and name. */
export type DeviceRecord = { id: string; name: string };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Accepts only a well-formed record from the renderer (never trust IPC input). */
export function parseDeviceRecord(value: unknown): DeviceRecord | null {
  const v = value as Partial<DeviceRecord> | null;
  if (!v || typeof v.id !== "string" || !UUID.test(v.id) || typeof v.name !== "string") return null;
  const name = v.name.trim();
  return name.length > 0 && name.length <= 60 ? { id: v.id, name } : null;
}

/**
 * Local data encrypted with a key held by the operating system (DSK-05): DPAPI on Windows, the Keychain on macOS.
 * Without a working keystore nothing is written: local data is never stored in the clear. `wipe` removes it all
 * (the computer was retired on the server).
 */
export class Vault {
  constructor(
    private readonly dir: string,
    private readonly keystore: Keystore,
  ) {}

  ready(): boolean {
    return this.keystore.isEncryptionAvailable();
  }

  has(name: string): boolean {
    return existsSync(join(this.dir, `${name}.bin`));
  }

  /** One encrypted file per name (names are ours, never from the renderer). */
  readSecret(name: string): string | null {
    const file = join(this.dir, `${name}.bin`);
    if (!this.keystore.isEncryptionAvailable() || !existsSync(file)) return null;
    try {
      return this.keystore.decryptString(readFileSync(file));
    } catch {
      return null; // copied from another computer, or damaged
    }
  }

  writeSecret(name: string, value: string): boolean {
    if (!this.keystore.isEncryptionAvailable()) return false;
    mkdirSync(this.dir, { recursive: true });
    const file = join(this.dir, `${name}.bin`);
    writeFileSync(`${file}.tmp`, this.keystore.encryptString(value), { mode: 0o600 });
    renameSync(`${file}.tmp`, file);
    return true;
  }

  removeSecret(name: string): void {
    rmSync(join(this.dir, `${name}.bin`), { force: true });
  }

  read(): DeviceRecord | null {
    const raw = this.readSecret("device");
    return raw ? parseDeviceRecord(JSON.parse(raw)) : null;
  }

  write(record: DeviceRecord): boolean {
    return this.writeSecret("device", JSON.stringify(record));
  }

  wipe(): void {
    rmSync(this.dir, { recursive: true, force: true });
  }
}
