/**
 * LIC-04: checks the signed license certificate (EdDSA JWS) in the browser and the desktop app. The public keys are
 * bundled with the build, by `kid`; add the new one and release before the server starts signing with it. The server
 * never trusts a certificate: this is for showing the plan, and works without a network.
 */
import bundled from "./licensePublicKeys.json";

export type LicenseClaims = {
  tid: string;
  plan: string;
  edition: string;
  validFrom: string;
  validUntil: string;
  graceUntil: string;
  exp: number;
};

/** kid → base64 SPKI Ed25519 public key. */
export type PublicKeys = Record<string, string>;

const bytes = (b64: string) => Uint8Array.from(atob(b64.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
const json = (part: string) => JSON.parse(new TextDecoder().decode(bytes(part))) as Record<string, unknown>;

/** The claims when the signature, key and business are good, whatever the dates say; otherwise null. */
export async function readLicenseCertificate(
  certificate: string,
  tenantId: string,
  keys: PublicKeys = bundled as PublicKeys,
): Promise<LicenseClaims | null> {
  try {
    const [head, body, signature] = certificate.split(".");
    if (!head || !body || !signature) return null;
    const header = json(head);
    const publicKey = header.alg === "EdDSA" ? keys[String(header.kid)] : undefined;
    if (!publicKey) return null;
    const key = await crypto.subtle.importKey("spki", bytes(publicKey), "Ed25519", false, ["verify"]);
    const good = await crypto.subtle.verify("Ed25519", key, bytes(signature), new TextEncoder().encode(`${head}.${body}`));
    if (!good) return null;
    const claims = json(body) as unknown as LicenseClaims;
    return claims.tid === tenantId ? claims : null;
  } catch {
    return null;
  }
}

/** The claims when the signature, key, business and lifetime are all good; otherwise null. */
export async function verifyLicenseCertificate(certificate: string, tenantId: string, keys: PublicKeys = bundled as PublicKeys, now: number = Date.now()): Promise<LicenseClaims | null> {
  const claims = await readLicenseCertificate(certificate, tenantId, keys);
  return claims && claims.exp * 1000 > now ? claims : null;
}
