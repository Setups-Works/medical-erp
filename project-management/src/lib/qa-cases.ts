import { FLOWS } from "./qa-flows";

/**
 * Hub → QA testing: turns the facts in src/generated/qa.json (scripts/build-qa.mjs) into test cases a person can follow.
 * A target is what one tester takes (a flow, a page or an endpoint); a case is one check on it. Case keys are stable
 * ("<target>#<case>"), so a result survives a re-generation. Pure functions, used by the API only.
 */

export type QaField = { name: string; required: boolean };
export type QaPage = {
  group: string; name: string; route: string; about: string; features: string[]; phase: string; backend: string; frontend: string;
  roles: string; qa: string; url: string; fields: QaField[]; buttons: string[]; uses: string[];
};
export type QaEndpoint = {
  method: string; path: string; tag: string; name: string; about: string; perm: string; open: boolean; query: string[]; headers: string[];
  required: string[]; body: unknown; upload: boolean; form: QaFormField[]; ok: string[];
};
export type QaFormField = { name: string; file: boolean };
export type QaFacts = { features: Record<string, string>; pages: QaPage[]; endpoints: QaEndpoint[] };

export type QaKind = "flow" | "page" | "endpoint";
export type QaCase = { id: string; title: string; type: string; steps: string[]; expected: string[] };
/** What the built-in sender needs to know about an endpoint. */
export type QaRequest = { method: string; path: string; query: string[]; headers: string[]; required: string[]; body: unknown; upload: boolean; form: QaFormField[]; open: boolean; ok: string[]; /** The endpoint that makes the record in the address. */ maker?: string };
export type QaTarget = {
  key: string; kind: QaKind; group: string; name: string; sub: string; about: string;
  /** Path in the web app to open, without the site address. Empty when it can only be reached by clicking. */
  url: string;
  owners: string[];
  /** First name of the planned tester (docs/team/OWNERSHIP_MATRIX.md). */
  planned: string;
  phase: string;
  curl?: string;
  request?: QaRequest;
  related: string[];
  cases: QaCase[];
};

const ROLES: Record<string, string> = {
  SA: "Super Admin (Marunthagam staff)", OW: "Business Owner", BM: "Branch Manager", PH: "Pharmacist", BO: "Billing Operator", IM: "Inventory Manager",
  AC: "Accountant", WM: "Wholesale Manager", SR: "Sales Representative", AU: "Auditor",
};
const roleName = (code: string) => ROLES[code] ?? code;

/** Field name → a good value and values the page must refuse (VALIDATION_AND_BUSINESS_RULES.md §4). First match wins. */
const RULES: { match: RegExp; good: string; bad: string[] }[] = [
  { match: /gstin/i, good: "33ABCDE1234F1Z7", bad: ["33ABCDE1234F1Z2 (wrong check digit)", "33ABC (too short)"] },
  { match: /^pan\b|pan number/i, good: "ABCDE1234F", bad: ["ABCD1234F", "12345ABCDE"] },
  { match: /e-?mail/i, good: "qa@seed.example", bad: ["qa@", "qa.example"] },
  { match: /mobile|phone|whatsapp number|office number/i, good: "9000000001", bad: ["12345", "1234567890 (must start with 6 to 9)"] },
  { match: /pin code|pincode/i, good: "600001", bad: ["0600", "012345"] },
  { match: /ifsc/i, good: "HDFC0000001", bad: ["HDFC1", "1234567890A"] },
  { match: /upi id/i, good: "qa@okbank", bad: ["qa", "qa@"] },
  { match: /hsn/i, good: "30049099", bad: ["123", "ABCD"] },
  { match: /%|percent/i, good: "10", bad: ["-1", "101", "10.555"] },
  { match: /expiry|valid to|valid until/i, good: "a date next year", bad: ["a date in the past", "31-02-2027"] },
  { match: /date|valid from|^from$|^to$/i, good: "today", bad: ["31-02-2027"] },
  { match: /quantity|qty|pack size/i, good: "10", bad: ["0", "-5", "abc"] },
  { match: /amount|price|rate|mrp|limit|cost|value|balance/i, good: "100.00", bad: ["-1", "10.555", "abc"] },
  { match: /days|months|minutes|hours/i, good: "30", bad: ["-1", "1.5", "abc"] },
  { match: /password/i, good: "a new 12-character password", bad: ["123"] },
  { match: /reason|note|remark/i, good: "QA test", bad: [] },
  { match: /^(city|district)$/i, good: "Chennai", bad: [] },
  { match: /^state$/i, good: "Tamil Nadu", bad: [] },
  { match: /^address/i, good: "12 Test Street", bad: [] },
  { match: /\bcode$/i, good: "QA1", bad: [] },
  { match: /name$/i, good: "QA Test 1", bad: [] },
];
const ruleOf = (name: string) => RULES.find((r) => r.match.test(name));
const SAVES = /^(save|add|create|post|issue|send|record|submit|confirm|invite|import|upload|sign|register|apply)/i;
const GENERIC = /^(try again|cancel|close|back|change|edit)$/i;
const list = (a: string[]) => a.map((x) => `“${x}”`).join(", ");

export const pageKey = (p: Pick<QaPage, "group" | "name">) => `page:${p.group}|${p.name}`;
export const endpointKey = (e: Pick<QaEndpoint, "method" | "path">) => `api:${e.method} ${e.path}`;

function pageCases(p: QaPage, facts: QaFacts): QaCase[] {
  const roles = p.roles.split(/\s+/).filter((r) => ROLES[r]);
  const everyone = roles.length === 0;
  const tester = everyone ? "a Business Owner" : `a ${roleName(roles.includes("OW") ? "OW" : roles[0])}`;
  const device = p.route.startsWith("desktop:") ? "desktop" : p.route.startsWith("mobile:") ? "phone" : "web";
  const record = p.route.includes("[");
  const parent = p.route.split("/[")[0].split("?")[0];
  const signedOut = /^\/(login|passkey|forgot-password|reset-password|invite|signup|verify|portal|status|trust|accessibility|track|store|\.well-known)/.test(p.route);
  const go =
    device === "desktop"
      ? [`Open the Marunthagam desktop app and sign in as ${tester}.`, `Open ${p.name} from the app’s menu.`]
      : device === "phone"
        ? [`On a phone, sign in as ${tester}.`, `Open ${p.name}.`]
        : signedOut
          ? ["Open a private browser window, so nobody is signed in.", record ? `Open a real ${p.name.toLowerCase()} link (${p.route}).` : `Go to ${p.route}.`]
          : record
            ? [`Sign in as ${tester}.`, `Go to ${parent}, open one record, and reach ${p.name} from it.`]
            : [`Sign in as ${tester}.`, `Go to ${p.route}.`];

  const calls = new Set(p.uses);
  const writes = p.uses.filter((u) => !u.startsWith("GET"));
  const save = p.buttons.find((b) => SAVES.test(b) && !/^add$/i.test(b));
  const actions = p.buttons.filter((b) => !GENERIC.test(b));
  const needed = p.fields.filter((f) => f.required);
  const checked = p.fields.flatMap((f) => { const r = ruleOf(f.name); return r?.bad.length ? [{ name: f.name, bad: r.bad }] : []; });
  const lists = facts.endpoints.filter((e) => e.method === "GET" && calls.has(`${e.method} ${e.path}`) && e.query.some((q) => /^page\b/.test(q)));
  const searchable = lists.some((e) => e.query.some((q) => /^(q|search|query|name)\b/.test(q)));

  const out: QaCase[] = [
    {
      id: "open", title: "The page opens and shows the right content", type: "Basic",
      steps: [...go, "Wait until it finishes loading.", "Press F5 to reload it."],
      expected: [`The page is ${p.name}: ${p.about}.`, "No error message, no blank area, and nothing says “Not built yet”.", "After the reload the same content comes back."],
    },
    ...p.features.map((id) => ({
      id: `feature-${id}`, title: `${id} works: ${facts.features[id] ?? "see FEATURES.md"}`, type: "Feature",
      steps: [...go, `On this page, use the part that does this: ${facts.features[id] ?? id}.`, "Finish the action, then reload the page."],
      expected: ["You can complete it from start to finish on this page.", "The numbers, names and dates shown are correct.", "The result is still there after the reload."],
    })),
  ];
  if (writes.length && p.fields.length)
    out.push({
      id: "save", title: "Save with correct values", type: "Form",
      steps: [...go, "Fill in the form with these values:", ...p.fields.slice(0, 25).map((f) => `  ${f.name}${f.required ? " (required)" : ""}: ${ruleOf(f.name)?.good ?? "any sensible value"}`), save ? `Press “${save}”.` : "Press the save button.", "Reload and open the same record again."],
      expected: ["A success message appears.", "Every value you typed is shown exactly as typed after the reload.", "The change is listed in Audit logs (/admin/audit) with your name and the time."],
    });
  if (writes.length && needed.length)
    out.push({
      id: "required", title: "Required fields cannot be left empty", type: "Form",
      steps: [...go, `Leave these empty: ${list(needed.map((f) => f.name))}.`, save ? `Press “${save}”.` : "Press the save button."],
      expected: ["Nothing is saved.", "Each empty field shows its own message beside it, in plain words.", "What you typed in the other fields stays."],
    });
  if (writes.length && checked.length)
    out.push({
      id: "wrong-values", title: "Wrong values are refused", type: "Form",
      steps: [...go, "Try each wrong value below, one at a time, and try to save:", ...checked.slice(0, 20).map((f) => `  ${f.name}: ${f.bad.join("  or  ")}`)],
      expected: ["Each wrong value is refused with a message beside that field.", "Nothing is saved until the value is corrected."],
    });
  if (actions.length)
    out.push({
      id: "buttons", title: "Every button works", type: "Buttons",
      steps: [...go, `Find and press each of these, one by one: ${list(actions)}.`, "Some appear only after you open a record or a form."],
      expected: ["Each button does what its name says.", "A button that cannot be used now is greyed out and the page says why.", "Cancel, Close and Esc leave without saving."],
    });
  if (lists.length)
    out.push({
      id: "list", title: searchable ? "Search, filters and pages of the list" : "Filters and pages of the list", type: "List",
      steps: [...go, ...(searchable ? ["Search for a name you can see, then for “zzzz”."] : []), "Use each filter, one at a time, then clear them.", "Go to the next page and back."],
      expected: [...(searchable ? ["The first search shows only matching rows. “zzzz” shows a clear “nothing found” message."] : []), "Each filter narrows the list, and clearing brings every row back.", "No row is repeated or missing between pages."],
    });
  if (writes.length)
    out.push({
      id: "twice", title: "Pressing save twice, or losing the internet, does no harm", type: "Safety",
      steps: [...go, "Fill in the form or start the action.", "Press the save button twice, very fast.", "Do it again, but switch off the internet just before saving. Then switch it on and retry."],
      expected: ["Only one record is created each time.", "Without internet you see a friendly message and your typing is not lost."],
    });
  if (signedOut) {
    // Nothing to refuse: these pages are for people who are not signed in.
  } else if (everyone)
    out.push({ id: "signed-out", title: "Signed-out visitors cannot open it", type: "Access", steps: ["Sign out.", device === "web" && !record ? `Go to ${p.route}.` : `Try to open ${p.name}.`], expected: ["You are sent to the sign-in page and see no data."] });
  else {
    const other = ["BO", "AC", "IM", "SR", "OW"].find((r) => !roles.includes(r));
    if (other)
      out.push({
        id: "role", title: "People without access are kept out", type: "Access",
        steps: [`Sign in as a ${roleName(other)}.`, "Look for the page in the menu.", device === "web" && !record ? `Type the address ${p.route} yourself.` : `Try to open ${p.name} yourself.`],
        expected: ["The page is not in the menu.", "Opening it directly says you have no access and shows no data.", `Should work for: ${roles.map(roleName).join(", ")}.`],
      });
  }
  if (record && !signedOut)
    out.push({
      id: "other-business", title: "Another business cannot see the record", type: "Access",
      steps: [`Open ${p.name} as business A and copy the address.`, "Sign in to business B in a private window.", "Paste the address."],
      expected: ["It says the record was not found. Nothing from business A is shown."],
    });
  if (device === "web")
    out.push({
      id: "screens", title: "Phone, dark mode and keyboard", type: "Look",
      steps: [...go, "Make the window 375 px wide (press F12, then the phone icon), then 1280 px.", "Switch to dark mode.", "Use only Tab, Enter and Esc to reach every control."],
      expected: ["No sideways scrolling and no text cut off at either width.", "Everything is readable in dark mode.", "You can always see which control is selected, and nothing needs the mouse."],
    });
  return out;
}

/** `{today}` in a sample body stays as it is here; qaTarget() (lib/qa.ts) puts in the date of the test. */
function curlFor(e: QaEndpoint): string {
  const needed = e.query.filter((q) => q.endsWith("*")).map((q) => `${q.slice(0, -1)}=VALUE`);
  const headers = e.headers.map((h) => (h === "Idempotency-Key" ? '-H "Idempotency-Key: $(uuidgen)"' : `-H "${h}: VALUE"`));
  return [
    `curl -i -X ${e.method} "$API${e.path}${needed.length ? `?${needed.join("&")}` : ""}"`,
    ...(e.open ? [] : ['-H "Authorization: Bearer $TOKEN"']),
    ...headers,
    ...(e.body ? ['-H "Content-Type: application/json"', `-d '${JSON.stringify(e.body, null, 2).replaceAll("'", "'\\''")}'`] : []),
    ...(e.upload ? ['-F "file=@test-file"'] : []),
  ].join(" \\\n  ");
}

function endpointCases(e: QaEndpoint): QaCase[] {
  const ids = e.path.match(/\{[^}]+\}/g) ?? [];
  const write = e.method !== "GET";
  const prepare = [
    ...(ids.length ? [`Check ${ids.join(", ")} above: it points at a real record of business A.`] : []),
    ...(e.query.length ? [`Query values: ${e.query.map((q) => (q.endsWith("*") ? `${q.slice(0, -1)} (required)` : q)).join(", ")}.`] : []),
    ...(e.body ? ["Look over the body above. It is filled in for you; correct any value the answer complains about."] : []),
    ...(e.upload ? ["Choose a small test file above."] : []),
  ];
  const out: QaCase[] = [
    {
      id: "ok", title: "A correct request works", type: "Basic",
      steps: [...(e.open ? [] : [`Business A’s owner is signed in for you${e.perm ? `, with the permission ${e.perm}` : ""}.`]), ...prepare, `Send ${e.method} ${e.path}.`],
      expected: [`Status ${e.ok.join(" or ")}.`, e.about || `The answer matches what it is for: ${e.name}.`, ...(write ? ["Reading the record again shows the change."] : ["Only your test business’s data is returned."])],
    },
  ];
  if (!e.open) out.push({ id: "no-token", title: "Refused without signing in", type: "Access", steps: ["Press Send. The Hub sends it without signing in."], expected: ["Status 401, and no data in the answer."] });
  if (e.perm) out.push({ id: "no-permission", title: "Refused without the permission", type: "Access", steps: [`Use the token of a user without ${e.perm}.`, `Send ${e.method} ${e.path}.`], expected: ["Status 403, and nothing is changed."] });
  if (!e.open && ids.some((i) => /id\}$/i.test(i))) out.push({ id: "other-business", title: "Another business gets “not found”", type: "Access", steps: ["The id above belongs to business A.", "Press Send. The Hub asks for it as business B."], expected: ["Status 404. The answer does not reveal that the record exists."] });
  if (e.required.length) out.push({ id: "missing", title: "Missing values are named", type: "Validation", steps: ["Press Send. The Hub sends an empty body, {}."], expected: ["Status 400 or 422, never 500.", `The answer names the missing values: ${e.required.join(", ")}.`, "Nothing is saved."] });
  if (e.headers.includes("Idempotency-Key")) out.push({ id: "repeat", title: "Repeating the request does not do it twice", type: "Safety", steps: ["Press Send. The Hub sends the same request twice with one Idempotency-Key."], expected: ["Both answers are the same.", "Only one record exists, and stock and money moved once."] });
  if (e.headers.includes("If-Match")) out.push({ id: "old-version", title: "An old version is refused", type: "Safety", steps: ["Press Send. The Hub sends a version in If-Match that is not the current one."], expected: ["Status 409 or 412. The record stays as it is."] });
  return out;
}

/** Every target with its cases, flows first. */
export function buildTargets(facts: QaFacts): QaTarget[] {
  const posts = new Set(facts.endpoints.filter((e) => e.method === "POST").map((e) => e.path));
  const usedBy = new Map<string, string[]>();
  for (const p of facts.pages) for (const u of p.uses) usedBy.set(u, [...(usedBy.get(u) ?? []), p.route]);
  return [
    ...FLOWS.map((f): QaTarget => ({ key: `flow:${f.id}`, kind: "flow", group: f.group, name: f.name, sub: f.pages.join(" → "), about: f.about, url: f.pages[0], owners: [], planned: "", phase: "", related: f.pages, cases: f.cases })),
    ...facts.pages.map((p): QaTarget => ({
      key: pageKey(p), kind: "page", group: p.group, name: p.name, sub: p.route, about: p.about, url: p.route.includes("[") || p.route.includes("…") ? "" : p.url && p.route,
      owners: [...new Set([p.frontend, p.backend])].filter((n) => /^[A-Z]/.test(n)), planned: p.qa, phase: p.phase, related: p.uses, cases: pageCases(p, facts),
    })),
    ...facts.endpoints.map((e): QaTarget => ({
      key: endpointKey(e), kind: "endpoint", group: e.tag, name: e.name, sub: `${e.method} ${e.path}`, about: e.about, url: "", owners: [], planned: "", phase: "", curl: curlFor(e),
      request: { method: e.method, path: e.path, query: e.query, headers: e.headers, required: e.required, body: e.body, upload: e.upload, form: e.form, open: e.open, ok: e.ok, maker: posts.has(e.path.split("/{")[0]) && e.path.includes("{") ? `api:POST ${e.path.split("/{")[0]}` : undefined },
      related: [...new Set(usedBy.get(`${e.method} ${e.path}`) ?? [])], cases: endpointCases(e),
    })),
  ];
}
