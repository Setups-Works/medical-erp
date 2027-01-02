import type { Customer, FieldCustomerSheet, FieldDay, FieldItemName, FieldMe, ItemSummary, MeResponse, Response } from "@marunthagam/api-client";
import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { session } from "@/api/session";
import { database } from "./database";

const pick = <T extends object, K extends keyof T>(from: T, keys: readonly K[]) => Object.fromEntries(keys.map((k) => [k, from[k]])) as Pick<T, K>;

type Day = { me: FieldMe; day: FieldDay; sheets: Record<string, FieldCustomerSheet>; names: FieldItemName[] };
const HOUR = 3_600_000;

/**
 * The few lists the phone keeps to read without a connection. Each one names the fields it keeps, so a field the API adds later, such as
 * something about a patient, is never saved by accident. Amounts stay the API's strings.
 */
const COPIES = {
  /** What this person may do. The server still checks every call. */
  me: { keep: (m: MeResponse) => pick(m, ["permissions"]) },
  edition: { keep: (e: Response<"/api/v1/me/edition", "get">) => pick(e, ["code"]) },
  medicines: { keep: (items: ItemSummary[]) => items.map((i) => pick(i, ["id", "code", "name", "composition", "packLabel", "manufacturerName", "schedule", "scheduleLabel", "rxRequired"])) },
  customers: { keep: (list: (Customer & { due?: string })[]) => list.map((c) => pick(c, ["id", "code", "name", "phone", "due"])) },
  /** A salesman's day. The business says for how many hours it may be used. */
  day: { keep: (d: Day) => pick(d, ["me", "day", "sheets", "names"]), hours: (d: Day) => d.me.offlineHours ?? 0 },
};
type Name = keyof typeof COPIES;
type Given<N extends Name> = Parameters<(typeof COPIES)[N]["keep"]>[0];
type Kept<N extends Name> = ReturnType<(typeof COPIES)[N]["keep"]>;

/** `savedAt`: null when it just came from the server, else when this copy was saved. Show it with `<SavedNote>`. */
export type Copied<T> = { data: T; savedAt: string | null };

const place = () => ({ person: session.get().person?.id, branch: session.branchId() ?? "" });

async function write(name: Name, data: unknown, { person, branch }: ReturnType<typeof place>) {
  if (!person) return;
  const { db } = await database();
  // Signed out while the answer was on its way.
  if (session.get().person?.id !== person) return;
  await db.runAsync("insert or replace into copy (person, branch, name, saved_at, data) values (?, ?, ?, ?, ?)", person, branch, name, new Date().toISOString(), JSON.stringify(data));
}

async function read<N extends Name>(name: N, now = Date.now()): Promise<Copied<Kept<N>> | null> {
  const { person, branch } = place();
  if (!person) return null;
  const { db } = await database();
  const row = await db.getFirstAsync<{ saved_at: string; data: string }>("select saved_at, data from copy where person = ? and branch = ? and name = ?", person, branch, name);
  if (!row) return null;
  const data = JSON.parse(row.data) as Kept<N>;
  const { hours } = COPIES[name] as { hours?: (d: Kept<N>) => number };
  const age = now - Date.parse(row.saved_at);
  // Younger than nothing: the phone's date was set back, so its age is unknown.
  if (hours && (age < 0 || age >= hours(data) * HOUR)) return null;
  return { data, savedAt: row.saved_at };
}

/**
 * A query function that saves what it gets, and gives the saved copy when the server does not answer. A refusal is passed on: someone who
 * lost a permission must not go on reading. `queryFn: withCopy("medicines", (signal) => …)`.
 */
export const withCopy =
  <N extends Name>(name: N, ask: (signal: AbortSignal) => Promise<Given<N>>) =>
  async ({ signal }: { signal: AbortSignal }): Promise<Copied<Kept<N>>> => {
    const from = place();
    try {
      const data = (COPIES[name].keep as (d: Given<N>) => Kept<N>)(await ask(signal));
      // Not being able to save must not keep the person from reading.
      await write(name, data, from).catch(() => undefined);
      return { data, savedAt: null };
    } catch (e) {
      const copy = isApiError(e) && isNoAnswerStatus(e.status) ? await read(name).catch(() => null) : null;
      if (copy) return copy;
      throw e;
    }
  };

/** Only the signed-in person's copies stay; after signing out none. */
export async function dropCopiesOfOthers() {
  const { db } = await database();
  await db.runAsync("delete from copy where person <> ?", session.get().person?.id ?? "");
}
