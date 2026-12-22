/**
 * Browser side of the hardware-key ceremonies (SEC-06). The server sends base64url strings; the browser needs
 * buffers. Nothing here decides anything: the server checks every answer.
 */
export function webauthnSupported(): boolean {
  return typeof window !== "undefined" && typeof window.PublicKeyCredential !== "undefined" && !!navigator.credentials;
}

export function toBuffer(b64url: string): ArrayBuffer {
  const pad = "=".repeat((4 - (b64url.length % 4)) % 4);
  const bin = atob((b64url + pad).replace(/-/g, "+").replace(/_/g, "/"));
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out.buffer;
}

export function toB64Url(buf: ArrayBuffer): string {
  const bytes = new Uint8Array(buf);
  let bin = "";
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

type Json = Record<string, unknown>;

/** Asks the key to make a new credential from the server's options. */
export async function createCredential(publicKey: Json): Promise<{ clientDataJSON: string; attestationObject: string }> {
  const pk = publicKey as unknown as {
    challenge: string;
    user: { id: string; name: string; displayName: string };
    excludeCredentials?: { type: "public-key"; id: string }[];
  } & Json;
  const cred = (await navigator.credentials.create({
    publicKey: {
      ...(pk as object),
      challenge: toBuffer(pk.challenge),
      user: { ...pk.user, id: toBuffer(pk.user.id) },
      excludeCredentials: (pk.excludeCredentials ?? []).map((c) => ({ ...c, id: toBuffer(c.id) })),
    } as PublicKeyCredentialCreationOptions,
  })) as PublicKeyCredential | null;
  if (!cred) throw new Error("No key answered.");
  const r = cred.response as AuthenticatorAttestationResponse;
  return { clientDataJSON: toB64Url(r.clientDataJSON), attestationObject: toB64Url(r.attestationObject) };
}

/** Asks one of the person's keys to sign the server's challenge. */
export async function signChallenge(c: { challenge: string; rpId: string; credentialIds: string[]; timeoutSeconds: number }) {
  const cred = (await navigator.credentials.get({
    publicKey: {
      challenge: toBuffer(c.challenge),
      rpId: c.rpId,
      timeout: c.timeoutSeconds * 1000,
      userVerification: "discouraged",
      allowCredentials: c.credentialIds.map((id) => ({ type: "public-key", id: toBuffer(id) })),
    },
  })) as PublicKeyCredential | null;
  if (!cred) throw new Error("No key answered.");
  const r = cred.response as AuthenticatorAssertionResponse;
  return {
    credentialId: toB64Url(cred.rawId),
    clientDataJSON: toB64Url(r.clientDataJSON),
    authenticatorData: toB64Url(r.authenticatorData),
    signature: toB64Url(r.signature),
  };
}
