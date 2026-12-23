import { createCipheriv, createDecipheriv, randomBytes, scryptSync } from "node:crypto";
import type { SignedBill } from "./signing";

/**
 * Emergency backup of the bills that have not reached the server (DSK-06). The file is encrypted with a passphrase the
 * person chooses (scrypt + AES-256-GCM), so it can leave the computer. The bills stay signed by this computer: restoring
 * them anywhere only queues them again, and the server still checks every signature and refuses duplicates.
 */

export const MIN_PASSPHRASE = 10;
const MAGIC = "MENO-BACKUP-1";
const MAX_BILLS = 10_000;

type Envelope = { format: string; salt: string; iv: string; tag: string; data: string };

const keyFrom = (passphrase: string, salt: Buffer) => scryptSync(passphrase, salt, 32);

export const goodPassphrase = (v: unknown): v is string => typeof v === "string" && v.length >= MIN_PASSPHRASE && v.length <= 200;

export function sealBackup(bills: readonly SignedBill[], passphrase: string, now: Date): string {
  const salt = randomBytes(16);
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", keyFrom(passphrase, salt), iv);
  const data = Buffer.concat([cipher.update(JSON.stringify({ exportedAt: now.toISOString(), bills }), "utf8"), cipher.final()]);
  const envelope: Envelope = { format: MAGIC, salt: salt.toString("base64"), iv: iv.toString("base64"), tag: cipher.getAuthTag().toString("base64"), data: data.toString("base64") };
  return JSON.stringify(envelope);
}

const isBill = (v: unknown): v is SignedBill => {
  const b = v as Partial<SignedBill> | null;
  return !!b && [b.deviceId, b.key, b.issuedAt, b.payload, b.signature].every((x) => typeof x === "string" && x.length > 0);
};

/** The bills in a backup file, or null for a wrong passphrase, a damaged file or anything else. */
export function openBackup(text: string, passphrase: string): SignedBill[] | null {
  try {
    const e = JSON.parse(text) as Envelope;
    if (e.format !== MAGIC) return null;
    const decipher = createDecipheriv("aes-256-gcm", keyFrom(passphrase, Buffer.from(e.salt, "base64")), Buffer.from(e.iv, "base64"));
    decipher.setAuthTag(Buffer.from(e.tag, "base64"));
    const plain = Buffer.concat([decipher.update(Buffer.from(e.data, "base64")), decipher.final()]).toString("utf8");
    const bills = (JSON.parse(plain) as { bills?: unknown }).bills;
    return Array.isArray(bills) && bills.length <= MAX_BILLS && bills.every(isBill) ? bills : null;
  } catch {
    return null;
  }
}
