import { createPrivateKey, createPublicKey, generateKeyPairSync, sign } from "node:crypto";

/** The signed form of an offline bill (contracts/sync/offline-bill-signature.md, version 1). */
export type SignedBill = { deviceId: string; key: string; issuedAt: string; payload: string; signature: string };

export function billMessage(b: Omit<SignedBill, "signature">): Buffer {
  return Buffer.from(["meno-offline-bill/v1", b.deviceId, b.key, b.issuedAt, b.payload].join("\n"), "utf8");
}

/** A new Ed25519 pair; the private half is returned as PEM and only ever stored through the vault. */
export function newDeviceKey(): string {
  return generateKeyPairSync("ed25519").privateKey.export({ type: "pkcs8", format: "pem" }).toString();
}

export function publicKeyOf(privatePem: string): string {
  return createPublicKey(createPrivateKey(privatePem)).export({ type: "spki", format: "der" }).toString("base64");
}

export function signBill(privatePem: string, bill: Omit<SignedBill, "signature">): SignedBill {
  return { ...bill, signature: sign(null, billMessage(bill), createPrivateKey(privatePem)).toString("base64") };
}
