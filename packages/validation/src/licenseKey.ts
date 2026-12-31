import { z } from "zod";

/**
 * The license key format (LIC-03, docs/architecture/LICENSING.md section 3). The same algorithm as
 * `LicenseKeyCodec.java` in marunthagam-api; both pass every case of contracts/licensing/license-key-vectors.json.
 * Change the vectors first, then both implementations.
 *
 * `MENO-` + 20 Crockford Base32 characters in four groups of five; the last one is a Luhn mod-32 check character over the
 * 19 before it. Reading rules: letters in any case, spaces / tabs / line breaks / no-break spaces / hyphens ignored,
 * I and L read as 1, O read as 0. The browser checks the shape and the check character before any request, so a typing
 * mistake is told at once; the server always checks again and answers every key problem the same way.
 * Never log or store a key: use `licenseKeyLast4` when a key must be shown.
 */

export const LICENSE_KEY_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const BASE = 32;
const PREFIX = "MENO";
const PAYLOAD = 20;
const MAX_INPUT = 100;

export type LicenseKeyProblem = "FORMAT" | "CHECK";
export type ParsedLicenseKey = { ok: true; canonical: string; display: string } | { ok: false; problem: LicenseKeyProblem };

function checkChar(data: string): string {
  let factor = 2;
  let sum = 0;
  for (let i = data.length - 1; i >= 0; i--) {
    const addend = factor * LICENSE_KEY_ALPHABET.indexOf(data.charAt(i));
    factor = factor === 2 ? 1 : 2;
    sum += Math.floor(addend / BASE) + (addend % BASE);
  }
  return LICENSE_KEY_ALPHABET.charAt((BASE - (sum % BASE)) % BASE);
}

/** Only ASCII letters are upper-cased, so the server and the browser read every other character the same way. */
function read(c: string): string {
  const u = c >= "a" && c <= "z" ? String.fromCharCode(c.charCodeAt(0) - 32) : c;
  return u === "I" || u === "L" ? "1" : u === "O" ? "0" : u;
}

export function parseLicenseKey(raw: string): ParsedLicenseKey {
  if (raw.length > MAX_INPUT) return { ok: false, problem: "FORMAT" };
  let s = "";
  for (const c of raw) {
    if (c === " " || c === "\t" || c === "\r" || c === "\n" || c === " " || c === "-") continue;
    s += read(c);
  }
  if (s.length !== PREFIX.length + PAYLOAD || !s.startsWith("MEN0")) return { ok: false, problem: "FORMAT" };
  const payload = s.slice(PREFIX.length);
  for (const c of payload) if (!LICENSE_KEY_ALPHABET.includes(c)) return { ok: false, problem: "FORMAT" };
  if (checkChar(payload.slice(0, PAYLOAD - 1)) !== payload.charAt(PAYLOAD - 1)) return { ok: false, problem: "CHECK" };
  const canonical = PREFIX + payload;
  return { ok: true, canonical, display: formatLicenseKey(canonical) };
}

/** `MENO-XXXXX-XXXXX-XXXXX-XXXXX` from a canonical key. */
export function formatLicenseKey(canonical: string): string {
  const p = canonical.slice(PREFIX.length);
  return `${PREFIX}-${p.slice(0, 5)}-${p.slice(5, 10)}-${p.slice(10, 15)}-${p.slice(15)}`;
}

/**
 * Groups what is typed or pasted as `MENO-XXXXX-XXXXX-XXXXX-XXXXX` while it is typed: upper case, separators dropped,
 * look-alikes read (I, L as 1, O as 0), a leading Marunthagam added when the person pasted only the 20 characters. Characters
 * outside the alphabet are kept so the mistake stays visible; the check then says what is wrong. At most one key's worth
 * of characters is kept.
 */
export function groupLicenseKeyInput(raw: string): string {
  let s = "";
  for (const c of raw) {
    if (c === " " || c === "\t" || c === "\r" || c === "\n" || c === "\u00a0" || c === "-") continue;
    s += c >= "a" && c <= "z" ? c.toUpperCase() : c;
  }
  if (s === "") return "";
  // Still typing the prefix (M, ME, MEN, MENO / MEN0): show it as it is.
  if (s.length <= PREFIX.length && /^M(E(N[O0]?)?)?$/.test(s)) return s.replace("0", "O");
  const body = /^MEN[O0]/.test(s) ? s.slice(PREFIX.length) : s;
  const payload = [...body].map((c) => (c === "I" || c === "L" ? "1" : c === "O" ? "0" : c)).slice(0, PAYLOAD);
  const groups: string[] = [];
  for (let i = 0; i < payload.length; i += 5) groups.push(payload.slice(i, i + 5).join(""));
  return `${PREFIX}-${groups.join("-")}`;
}

export function licenseKeyLast4(canonicalOrDisplay: string): string {
  return canonicalOrDisplay.replace(/[^0-9A-Za-z]/g, "").slice(-4);
}

/** Friendly words for what is wrong with a typed key; `undefined` when it is fine. */
export function licenseKeyMessage(raw: string): string | undefined {
  const r = parseLicenseKey(raw);
  if (r.ok) return undefined;
  return r.problem === "CHECK"
    ? "That key has a typing mistake. Check it against the one you were given."
    : "That doesn't look like a Marunthagam license key. It starts with Marunthagam and has 20 more letters and numbers.";
}

export const licenseKeyForm = z.object({
  licenseKey: z
    .string()
    .trim()
    .min(1, "Enter your license key.")
    .superRefine((v, ctx) => {
      const message = licenseKeyMessage(v);
      if (message) ctx.addIssue({ code: "custom", message });
    }),
});
export type LicenseKeyFormInput = z.input<typeof licenseKeyForm>;
export type LicenseKeyFormValues = z.output<typeof licenseKeyForm>;
