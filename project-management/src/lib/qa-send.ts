import { createCipheriv, createDecipheriv, createHash, randomBytes, randomUUID } from "node:crypto";

/**
 * Sends an endpoint's request from the Hub to the staging API, signed in as a made-up test business. Plain functions
 * without the database, so they can be tried on their own; src/lib/qa-account.ts keeps the accounts.
 */
export type Slot = "A" | "B";
export type Login = { email: string; password: string; business: string };
export type Draft = { path: Record<string, string>; query: Record<string, string>; headers: Record<string, string>; body: string; missing: string[] };
export type Reply = { status: number; ms: number; type: string; body: string };
export type Attachment = { name: string; type: string; data: string };
type Spec = { method: string; path: string; query: string[]; headers: string[]; required: string[]; body: unknown; upload: boolean; form: { name: string; file: boolean }[] };
type Json = Record<string, unknown>;

/** Set by the server only, never by a visitor: the Hub must not become a way to call any address. */
export function qaApi(): string {
  const url = (process.env.HUB_QA_API ?? "https://meno-api-staging.azurewebsites.net").replace(/\/+$/, "");
  if (/prod/i.test(url)) throw new Error("HUB_QA_API looks like production. QA testing only runs on staging or a local API.");
  return url;
}

const ID = "00000000-0000-0000-0000-000000000000";
const LIMIT = 200_000;
const isObject = (v: unknown): v is Json => !!v && typeof v === "object" && !Array.isArray(v);

// ---------------------------------------------------------------- calling the API

async function http(method: string, path: string, init: { token?: string; headers?: Record<string, string>; body?: string | FormData } = {}): Promise<Reply> {
  const from = Date.now();
  const res = await fetch(qaApi() + path, {
    method,
    redirect: "manual",
    signal: AbortSignal.timeout(25_000),
    headers: { ...(typeof init.body === "string" ? { "Content-Type": "application/json" } : {}), ...init.headers, ...(init.token ? { Authorization: `Bearer ${init.token}` } : {}) },
    body: init.body,
  });
  const type = res.headers.get("content-type") ?? "";
  const text = /json|text|xml|csv|javascript/.test(type) ? await res.text() : `(${(await res.arrayBuffer()).byteLength} bytes of ${type || "data"})`;
  return { status: res.status, ms: Date.now() - from, type, body: text.length > LIMIT ? `${text.slice(0, LIMIT)}\n… cut` : text };
}
const json = (r: Reply): unknown => {
  try {
    return JSON.parse(r.body);
  } catch {
    return null;
  }
};

const tokens = new Map<string, { token: string; until: number }>();
async function tokenFor(login: Login, fresh = false): Promise<string> {
  const hit = tokens.get(login.email);
  if (hit && !fresh && hit.until > Date.now()) return hit.token;
  const r = await http("POST", "/api/v1/auth/login", { body: JSON.stringify({ identifier: login.email, password: login.password }) });
  const token = (json(r) as { accessToken?: string } | null)?.accessToken;
  if (r.status === 429) throw new Error("Staging is limiting sign-ins. Wait a few minutes, then try again.");
  if (!token) throw new Error(`The test business could not sign in (status ${r.status}). An admin can make a new one in How to test.`);
  tokens.set(login.email, { token, until: Date.now() + 4 * 60_000 });
  return token;
}
/** As a signed-in business. A 401 may only mean an old or signed-out token, so it signs in again once. */
async function signedIn(login: Login, method: string, path: string, init: { headers?: Record<string, string>; body?: string | FormData } = {}) {
  const first = await http(method, path, { ...init, token: await tokenFor(login) });
  return first.status === 401 ? http(method, path, { ...init, token: await tokenFor(login, true) }) : first;
}

export async function send(spec: Spec, login: Login | null, r: Omit<Draft, "missing">, file?: Attachment): Promise<Reply> {
  const path = spec.path.replace(/\{([^}]+)\}/g, (_, n: string) => {
    const v = r.path[n]?.trim();
    // "." and ".." would leave the endpoint's own address
    if (!v || /^\.+$/.test(v)) throw new Error(`Fill in ${n} first.`);
    return encodeURIComponent(v);
  });
  const known = new Set(spec.query.map((q) => q.replace("*", "")));
  const query = new URLSearchParams(Object.entries(r.query).filter(([k, v]) => known.has(k) && v !== ""));
  const headers = Object.fromEntries(Object.entries(r.headers).filter(([k, v]) => spec.headers.includes(k) && k !== "Authorization" && v !== ""));
  const to = `${path}${query.size ? `?${query}` : ""}`;
  if (spec.upload) {
    if (!file) throw new Error("Choose a file first.");
    const form = new FormData();
    form.append(spec.form.find((f) => f.file)?.name ?? "file", new Blob([Buffer.from(file.data, "base64")], { type: file.type }), file.name);
    for (const f of spec.form) if (!f.file && r.path[`form.${f.name}`]) form.append(f.name, r.path[`form.${f.name}`]);
    const sent = { headers, body: form };
    return login ? signedIn(login, spec.method, to, sent) : http(spec.method, to, sent);
  }
  const init = { headers, ...(spec.body !== null && spec.method !== "GET" ? { body: r.body } : {}) };
  return login ? signedIn(login, spec.method, to, init) : http(spec.method, to, init);
}

// ---------------------------------------------------------------- filling in a request

/** Names that do not match the address of their list. */
const SAME: Record<string, string> = { party: "customers", company: "firms", sale: "invoices", ledger: "accounts" };
const plural = (s: string) => (s.endsWith("y") ? `${s.slice(0, -1)}ies` : /(s|ch|x)$/.test(s) ? `${s}es` : `${s}s`);

function listOf(name: string, lists: string[]): string | undefined {
  const base = name.replace(/Id$/, "").replace(/^(from|to|default|parent|keep|merge)(?=[A-Z])/, "").replace(/^[A-Z]/, (c) => c.toLowerCase());
  const last = SAME[base] ?? plural(base.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`));
  return lists.filter((p) => p.endsWith(`/${last}`) && !p.includes("/platform/")).sort((a, b) => a.length - b.length)[0];
}

/** Today and the one-time names become marks, so a saved request is new again when it is filled in. */
const STAMP = /\bQA test [0-9A-Z]{6}\b/g;
export const toSample = (text: string) => text.replaceAll(indiaToday(), "{today}").replace(STAMP, "QA test {new}").replace(/"Q[0-9A-Z]{6}"/g, '"Q{new}"');
const fromSample = (text: string, stamp: string) => text.replaceAll("{today}", indiaToday()).replaceAll("{new}", stamp);
export type Sample = { body: string; query: Record<string, string> };

/** The first record of a list answer, whatever its property is called. */
function firstRow(v: unknown): Json | null {
  const rows = Array.isArray(v) ? v : isObject(v) ? ((Array.isArray(v.items) ? v.items : Object.values(v).find((x) => Array.isArray(x) && isObject(x[0]))) as unknown[] | undefined) : undefined;
  return isObject(rows?.[0]) ? rows[0] : null;
}

/**
 * A request ready to send: ids of real records of the test business, the version of the record in If-Match, a new
 * Idempotency-Key, today's date, and for a change the record as it is now. `missing` names what has no record yet.
 */
export async function fill(spec: Spec, login: Login, lists: string[], gets: Set<string>, saved: Sample | null = null): Promise<Draft> {
  const missing = new Set<string>();
  const rows = new Map<string, Promise<Json | null>>();
  const row = (path: string) => {
    if (!rows.has(path)) rows.set(path, signedIn(login, "GET", path).then((r) => (r.status === 200 ? firstRow(json(r)) : null), () => null));
    return rows.get(path)!;
  };
  const today = indiaToday();
  // Names and codes must be new each time, or the second request is refused as a duplicate
  const stamp = Date.now().toString(36).slice(-6).toUpperCase();

  // Codes a list offers, such as the reasons of a return, come from the section's own /options
  const section = spec.path.split("/{")[0];
  const offered = lists.filter((p) => p.endsWith("/options") && section.startsWith(p.replace("/options", ""))).sort((a, b) => b.length - a.length)[0];
  let choices: Promise<Json> | undefined;
  async function choice(name: string): Promise<unknown> {
    if (!offered) return undefined;
    choices ??= signedIn(login, "GET", offered).then((r) => { const v = json(r); return isObject(v) ? v : {}; }, () => ({}));
    const base = name.replace(/(Code|Id)$/, "").toLowerCase();
    const from = Object.entries(await choices).find(([k, v]) => Array.isArray(v) && v.length > 0 && (k.toLowerCase() === plural(base) || k.toLowerCase().endsWith(plural(base))))?.[1] as unknown[] | undefined;
    const first = from?.[0];
    return isObject(first) ? (name.endsWith("Id") ? first.id : (first.code ?? first.value ?? first.key)) : first;
  }

  const path: Record<string, string> = {};
  let record: Json | null = null;
  for (const m of spec.path.matchAll(/\{([^}]+)\}/g)) {
    const name = m[1];
    const parent = spec.path.slice(0, m.index! - 1);
    const from = lists.includes(parent) ? parent : listOf(name, lists);
    const found = from ? await row(from) : null;
    const value = found?.[name] ?? (/id$/i.test(name) ? found?.id : (found?.code ?? found?.key));
    path[name] = value === undefined || value === null ? "" : String(value);
    if (!path[name]) missing.add(name);
    else if (!record) {
      const one = spec.path.slice(0, m.index! + m[0].length);
      const r = gets.has(one) ? await signedIn(login, "GET", one.replace(/\{[^}]+\}/, encodeURIComponent(path[name]))) : null;
      const full = r?.status === 200 ? json(r) : null;
      record = isObject(full) ? full : found;
    }
  }

  async function real(v: unknown, name: string, now: unknown, top: boolean): Promise<unknown> {
    if (isObject(v)) {
      const out: Json = {};
      for (const [k, x] of Object.entries(v)) {
        const before = missing.size;
        const value = await real(x, k, isObject(now) ? now[k] : undefined, false);
        // Optional and nothing real to put in it: better left out than wrong
        const optional = top && spec.required.length > 0 && !spec.required.includes(k) && !/name$|narration/i.test(k);
        if (optional && (missing.size > before || (typeof value === "string" && value.startsWith("QA tes")))) {
          for (const m of [...missing].slice(before)) missing.delete(m);
          continue;
        }
        out[k] = value;
      }
      return out;
    }
    if (spec.method !== "POST" && now !== undefined && now !== null && typeof now !== "object" && !top) return now;
    if (Array.isArray(v)) return Promise.all(v.map((x) => real(x, name.replace(/Ids$/, "Id"), undefined, false)));
    if (v === ID) {
      if (name === "id") return randomUUID();
      const from = listOf(name, lists);
      const id = (from ? (await row(from))?.id : undefined) ?? (await choice(name));
      if (!id) missing.add(name);
      return id ?? v;
    }
    if (v === "QA test" || v === "QA tes") {
      const offer = await choice(name);
      if (offer !== undefined) return offer;
      if (/pct$/i.test(name)) return "0";
      return /name$/i.test(name) || /No$/.test(name) ? `QA test ${stamp}` : v;
    }
    if (v === "QA1" && /code/i.test(name)) return `Q${stamp}`;
    const day = /expir|validTo|validUntil|^until|dueDate|endDate|endsOn/i.test(name) ? `${Number(today.slice(0, 4)) + 1}-${today.slice(5, 7)}-01` : today;
    return typeof v === "string" ? v.replaceAll("{today}", day) : v;
  }
  for (const f of spec.form) if (!f.file) path[`form.${f.name}`] = "";
  // A saved request keeps its ids: they are records of the same test business. A change starts from the record as it is now.
  const before = new Set(missing);
  let body = await real(spec.body, "", record, true);
  if (saved?.body && spec.method === "POST") {
    body = JSON.parse(fromSample(saved.body, stamp));
    for (const m of missing) if (!before.has(m)) missing.delete(m);
  }
  if (spec.path === "/api/v1/auth/login") body = { identifier: login.email, password: login.password };

  const headers: Record<string, string> = {};
  for (const h of spec.headers) {
    if (h === "Authorization") continue;
    if (h === "Idempotency-Key") headers[h] = randomUUID();
    else if (h === "If-Match") {
      headers[h] = record?.version === undefined ? "" : `"${String(record.version)}"`;
      if (!headers[h]) missing.add(h);
    } else headers[h] = "";
  }
  const query: Record<string, string> = {};
  for (const q of spec.query) {
    const name = q.replace("*", "");
    query[name] = "";
    if (name === "page") query[name] = "0";
    else if (name === "size") query[name] = "20";
    else if (q.endsWith("*")) {
      if (/id$/i.test(name)) query[name] = String((await row(listOf(name, lists) ?? ""))?.id ?? "");
      else if (/month/i.test(name)) query[name] = today.slice(0, 7);
      else if (/date|^from$|^to$|^on$|asOf/i.test(name)) query[name] = today;
      if (!query[name]) missing.add(name);
    }
  }
  for (const [k, v] of Object.entries(saved?.query ?? {})) {
    if (k in query && v) {
      query[k] = fromSample(v, stamp);
      missing.delete(k);
    }
  }
  return { path, query, headers, body: spec.body === null ? "" : JSON.stringify(body, null, 2), missing: [...missing] };
}

// ---------------------------------------------------------------- making a test business

/** Made-up contact and address, the same shape as scripts/dev/seed-staging.data.json. */
const party = (name: string, kind: string, n: number) => ({
  name, kind, registrationType: "UNREGISTERED", licences: [],
  contacts: [{ type: "PRIMARY", person: `QA Contact ${n}`, mobile: `90000000${n}` }],
  addresses: [{ type: "BILLING", line1: `${n} Sample Street`, pincode: "600001", stateCode: "33", city: "Chennai" }],
});
const PLACE = { addressLine1: "1 Sample Street", pin: "600001", city: "Chennai", stateCode: "33" };
const indiaToday = () => new Date(Date.now() + 5.5 * 3_600_000).toISOString().slice(0, 10);

export async function signUp(slot: Slot): Promise<Login> {
  const options = json(await http("GET", "/api/v1/auth/signup/options")) as { termsVersion?: string } | null;
  const stamp = Date.now();
  const login = { email: `qa-${slot.toLowerCase()}-${stamp}@seed.example`, password: `Qa9-${randomBytes(12).toString("hex")}`, business: `QA Business ${slot}` };
  const r = await http("POST", "/api/v1/auth/signup", {
    headers: { "Idempotency-Key": randomUUID() },
    body: JSON.stringify({ ownerName: "QA Owner", mobile: `9${String(stamp).slice(-9)}`, email: login.email, password: login.password, businessName: login.business, stateCode: "33", startWith: "TRIAL", acceptedTermsVersion: options?.termsVersion ?? "" }),
  });
  if (r.status !== 200 && r.status !== 201) throw new Error(`Staging refused the sign-up (status ${r.status}): ${r.body.slice(0, 200)}`);
  return login;
}

/** A working shop: firm, branch, books, GST rate, medicines, a posted purchase and a bill. Returns what was refused. */
export async function setUp(login: Login): Promise<string[]> {
  const failed: string[] = [];
  const call = async (method: string, path: string, body?: unknown, headers: Record<string, string> = {}): Promise<Json> => {
    const r = await signedIn(login, method, path, { headers, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    if (r.status >= 300) failed.push(`${method} ${path}: ${r.status} ${(json(r) as Json | null)?.detail ?? ""}`.trim());
    const v = json(r);
    return isObject(v) ? v : {};
  };
  /** Makes a record, or takes the one already there, so the set-up can run again after a failure. */
  const make = async (path: string, body: Json & { name: string }): Promise<Json> => {
    const q = await signedIn(login, "GET", `${path}?q=${encodeURIComponent(body.name)}`);
    return (q.status === 200 && firstRow(json(q))) || call("POST", path, body);
  };
  const once = () => ({ "Idempotency-Key": randomUUID() });
  const today = indiaToday();
  const fy = `${Number(today.slice(0, 4)) - (today.slice(5, 7) < "04" ? 1 : 0)}-04-01`;
  await call("PUT", "/api/v1/onboarding/business", { businessType: "RETAIL", branchCount: "ONE", catalogueSize: "UNDER_2000", currentSoftware: "NONE", language: "EN" });
  await call("PUT", "/api/v1/onboarding/company", { registrationType: "REGULAR", gstin: "33ABCDE1234F1Z7", legalName: login.business, pan: "ABCDE1234F", ...PLACE });
  await make("/api/v1/onboarding/branches", { name: "Main shop", code: "HO", ...PLACE });
  await call("PUT", "/api/v1/onboarding/books", { booksStartDate: fy, financialYearStart: fy });
  // A sample rate for test bills only, not a statement about what medicines are taxed at
  const rate = await call("POST", "/api/v1/tax-rates", { rate: "5", validFrom: fy });
  await call("POST", "/api/v1/hsn-rates", { hsn: "30049099", taxRateId: rate.id, validFrom: fy });
  const items: Json[] = [];
  for (const [i, name] of ["Paracetamol 500 Tablet", "Cetirizine 10 Tablet", "Cough Syrup 100 ml"].entries())
    items.push(await make("/api/v1/items", { code: `QA00${i + 1}`, name, genericName: name.split(" ")[0], hsnCode: "30049099", shelfLifeMonths: 24 }));
  const supplier = await make("/api/v1/suppliers", party("QA Distributors", "DISTRIBUTOR", 21));
  await make("/api/v1/customers", party("QA Retail Chemists", "RETAILER", 31));
  await make("/api/v1/doctors", { name: "QA Doctor" });
  const bought = await call("POST", "/api/v1/purchase-invoices", { supplierId: supplier.id, supplierInvoiceNo: `QA-${Date.now()}`, supplierInvoiceDate: today, lines: items.map((x, i) => ({ itemId: x.id, batchNo: `QAB${i + 1}`, expiry: `12/${Number(today.slice(0, 4)) + 3}`, qty: "1000", freeQty: "100", rate: "24.00", mrp: "33.60" })) }, once());
  await call("POST", `/api/v1/purchase-invoices/${bought.id}/post`, undefined, { "If-Match": `"${bought.version ?? 0}"` });
  const found = firstRow(await call("GET", "/api/v1/pos/items?q=Paracetamol"));
  const batch = (found?.batches as Json[] | undefined)?.[0];
  await call("POST", "/api/v1/pos/bills", { lines: [{ itemId: found?.id, batchId: batch?.id, qty: "2", discountPct: "10" }], payments: [{ tender: "CASH", amount: "100" }] }, once());
  return failed;
}

// ---------------------------------------------------------------- keeping the password

const secretKey = () => createHash("sha256").update(`qa-account:${process.env.HUB_SESSION_SECRET ?? "dev"}`).digest();
export function seal(text: string): string {
  const iv = randomBytes(12);
  const c = createCipheriv("aes-256-gcm", secretKey(), iv);
  const data = Buffer.concat([c.update(text, "utf8"), c.final()]);
  return [iv, c.getAuthTag(), data].map((b) => b.toString("base64")).join(".");
}
/** null when the Hub's secret changed since: the account is then made again. */
export function unseal(sealed: string): string | null {
  try {
    const [iv, tag, data] = sealed.split(".").map((x) => Buffer.from(x, "base64"));
    const d = createDecipheriv("aes-256-gcm", secretKey(), iv);
    d.setAuthTag(tag);
    return Buffer.concat([d.update(data), d.final()]).toString("utf8");
  } catch {
    return null;
  }
}
