import { generateKeyPairSync, sign } from "node:crypto";
import { describe, expect, it } from "vitest";
import { verifyLicenseCertificate } from "@/lib/licenseCertificate";

const { publicKey, privateKey } = generateKeyPairSync("ed25519");
const keys = { k1: publicKey.export({ type: "spki", format: "der" }).toString("base64") };
const b64 = (v: unknown) => Buffer.from(JSON.stringify(v)).toString("base64url");
const certificate = (claims: object, kid = "k1") => {
  const input = `${b64({ alg: "EdDSA", kid })}.${b64(claims)}`;
  return `${input}.${sign(null, Buffer.from(input), privateKey).toString("base64url")}`;
};
const now = 1_800_000_000_000;
const claims = { tid: "t1", plan: "STD", exp: now / 1000 + 60 };

describe("verifyLicenseCertificate", () => {
  it("accepts a good certificate", async () => {
    expect((await verifyLicenseCertificate(certificate(claims), "t1", keys, now))?.plan).toBe("STD");
  });
  it("refuses a changed, foreign, expired or unknown-key certificate", async () => {
    const [head, , signature] = certificate(claims).split(".");
    expect(await verifyLicenseCertificate(`${head}.${b64({ ...claims, plan: "PRO" })}.${signature}`, "t1", keys, now)).toBeNull();
    expect(await verifyLicenseCertificate(certificate(claims), "t2", keys, now)).toBeNull();
    expect(await verifyLicenseCertificate(certificate(claims), "t1", keys, now + 61_000)).toBeNull();
    expect(await verifyLicenseCertificate(certificate(claims, "k2"), "t1", keys, now)).toBeNull();
  });
});
