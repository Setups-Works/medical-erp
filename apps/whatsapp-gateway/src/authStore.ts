// The linked phone's keys are as good as the phone itself, so they never sit on disk in the clear.
import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";
import { mkdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { join } from "node:path";

export interface Codec {
  replacer: (key: string, value: unknown) => unknown;
  reviver: (key: string, value: unknown) => unknown;
}

const IV = 12;
const TAG = 16;

/** One AES-256-GCM encrypted file per record, bound to its own name so files cannot be swapped. */
export class EncryptedStore {
  private readonly dir: string;
  private readonly key: Buffer;
  private readonly codec: Codec;

  constructor(dir: string, key: Buffer, codec: Codec) {
    if (key.length !== 32) throw new Error("The session key must be 32 bytes.");
    this.dir = dir;
    this.key = key;
    this.codec = codec;
  }

  private file(name: string): string {
    return join(this.dir, Buffer.from(name).toString("base64url"));
  }

  async read(name: string): Promise<unknown> {
    let raw: Buffer;
    try {
      raw = await readFile(this.file(name));
    } catch (e) {
      if ((e as NodeJS.ErrnoException).code === "ENOENT") return null;
      throw e;
    }
    const decipher = createDecipheriv("aes-256-gcm", this.key, raw.subarray(0, IV));
    decipher.setAAD(Buffer.from(name));
    decipher.setAuthTag(raw.subarray(IV, IV + TAG));
    const text = Buffer.concat([decipher.update(raw.subarray(IV + TAG)), decipher.final()]).toString("utf8");
    return JSON.parse(text, this.codec.reviver);
  }

  async write(name: string, value: unknown): Promise<void> {
    const iv = randomBytes(IV);
    const cipher = createCipheriv("aes-256-gcm", this.key, iv);
    cipher.setAAD(Buffer.from(name));
    const body = Buffer.concat([cipher.update(JSON.stringify(value, this.codec.replacer), "utf8"), cipher.final()]);
    await mkdir(this.dir, { recursive: true, mode: 0o700 });
    const tmp = `${this.file(name)}.${randomBytes(4).toString("hex")}.tmp`;
    await writeFile(tmp, Buffer.concat([iv, cipher.getAuthTag(), body]), { mode: 0o600 });
    await rename(tmp, this.file(name));
  }

  async remove(name: string): Promise<void> {
    await rm(this.file(name), { force: true });
  }
}
