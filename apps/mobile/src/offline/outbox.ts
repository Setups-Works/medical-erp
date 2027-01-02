import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { useSyncExternalStore } from "react";
import { problemMessage } from "@/api/problem";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { database } from "./database";
import { type AnswerOf, arrivedBefore, type BodyOf, type KindName, KINDS, mayKeep, sendEntry } from "./kinds";

/** A 4xx is the server's decision, so a person has to look. `details`: the whole Problem Details, such as the changed prices. */
export type Problem = { code: string; message: string; details: Record<string, unknown> };
export type Entry<K extends KindName = KindName> = {
  id: string;
  kind: K;
  /** Which one, in the person's words: the customer's or the count's name. */
  label: string;
  body: BodyOf<K>;
  madeAt: string;
  /** Written before each attempt, so after a crash too it is known that the server may have it. */
  attempts: number;
  problem: Problem | null;
};
export type Outbox = {
  /** This person's own, oldest first. */
  entries: Entry[];
  sending: string | null;
  /** False in Expo Go: gone when the app closes. */
  lasting: boolean;
  /** Work from before could not be read on this phone. */
  lost: boolean;
};
export type Outcome<K extends KindName> = { sent: true; answer: AnswerOf<K> } | { sent: false; entry: Entry<K> };

const FIRST_WAIT = 5_000;
const LONGEST_WAIT = 5 * 60_000;
/** 5 s, 10 s, 20 s … up to 5 minutes, and never all phones of a shop at the same moment. */
export const waitAfter = (failures: number, chance = Math.random()) => Math.min(FIRST_WAIT * 2 ** (failures - 1), LONGEST_WAIT) * (0.8 + 0.4 * chance);

/** No answer, or "not now". Anything else the server says about the document itself. 401: signed out or locked, so it waits for its person. */
const isPassing = (status: number) => status === 0 || status === 401 || status === 408 || status === 429 || status >= 500;
/** Nothing else would get through either. */
const isForAll = (status: number) => isNoAnswerStatus(status) || status === 401 || status === 429;

// Running time, not the clock: a phone whose date is set back must not wait for a day.
const clock = () => performance.now();

let state: Outbox = { entries: [], sending: null, lasting: true, lost: false };
const listeners = new Set<() => void>();
const show = (next: Partial<Outbox>) => {
  state = { ...state, ...next };
  listeners.forEach((l) => l());
};

/** When to try again: one document after its own failure, all of them after no answer. */
const due = new Map<string, number>();
const failures = new Map<string, number>();
let allDue = 0;
let allFailures = 0;
let timer: ReturnType<typeof setTimeout> | undefined;
let running: Promise<void> | null = null;
const asking = new Map<string, ((o: Outcome<KindName>) => void)[]>();

const owner = () => (session.get().status === "signedIn" ? session.get().person?.id : undefined);

type Row = { id: string; kind: string; label: string; body: string; made_at: string; attempts: number; problem: string | null };

async function load() {
  const person = session.get().person?.id;
  const { db, lasting, lost } = await database();
  const rows = person ? await db.getAllAsync<Row>("select id, kind, label, body, made_at, attempts, problem from outbox where person = ? order by seq", person) : [];
  if (session.get().person?.id !== person) return;
  // A kind a newer version of the app made stays in the database, and is sent by that version.
  const entries = rows.filter((r) => r.kind in KINDS).map((r) => ({ id: r.id, kind: r.kind, label: r.label, body: JSON.parse(r.body), madeAt: r.made_at, attempts: r.attempts, problem: r.problem ? JSON.parse(r.problem) : null }) as Entry);
  show({ entries, lasting, lost: lost || state.lost });
}

function tell(id: string, outcome: (entry: Entry | undefined) => Outcome<KindName> | undefined) {
  const o = outcome(state.entries.find((e) => e.id === id));
  if (!o) return;
  asking.get(id)?.forEach((f) => f(o));
  asking.delete(id);
}

/** One attempt. True when the next one may be tried at once. */
async function attempt(entry: Entry): Promise<boolean> {
  const { db } = await database();
  const { changes } = await db.runAsync("update outbox set attempts = attempts + 1 where id = ?", entry.id);
  if (!changes) {
    await load(); // Removed a moment ago.
    return true;
  }
  let answer: unknown;
  try {
    try {
      answer = await sendEntry(entry.kind, entry.body, entry.id);
    } catch (e) {
      if (!isApiError(e) || isPassing(e.status)) throw e;
      let before: unknown = null;
      try {
        before = await arrivedBefore(entry.kind, entry.body, entry.id, e);
      } catch (asked) {
        if (isApiError(asked) && isPassing(asked.status)) throw asked;
      }
      if (before === null) throw e;
      answer = before;
    }
  } catch (e) {
    if (isApiError(e) && isPassing(e.status)) {
      const n = (failures.get(entry.id) ?? 0) + 1;
      failures.set(entry.id, n);
      if (isForAll(e.status)) {
        allFailures += 1;
        allDue = clock() + waitAfter(allFailures);
      } else {
        allFailures = 0;
        due.set(entry.id, clock() + waitAfter(n));
      }
      await load();
      tell(entry.id, (now) => now && { sent: false, entry: now });
      return !isForAll(e.status);
    }
    const problem: Problem = isApiError(e)
      ? { code: e.code, message: problemMessage(e, "The server did not accept this."), details: e.problem }
      : { code: "APP_ERROR", message: "The app could not send this. Update the app and try again.", details: {} };
    await db.runAsync("update outbox set problem = ? where id = ?", JSON.stringify(problem), entry.id);
    allFailures = 0;
    await load();
    tell(entry.id, (now) => now && { sent: false, entry: now });
    return true;
  }
  // Only now: until the server has answered, this row is the only proof that the document exists.
  await db.runAsync("delete from outbox where id = ?", entry.id);
  due.delete(entry.id);
  failures.delete(entry.id);
  allFailures = 0;
  await load();
  tell(entry.id, () => ({ sent: true, answer: answer as AnswerOf<KindName> }));
  return true;
}

/** In the order they were made, one at a time. One the server refuses does not hold up the rest. */
async function work() {
  let sent = false;
  try {
    for (;;) {
      if (!owner() || clock() < allDue) break;
      const next = state.entries.find((e) => !e.problem && (due.get(e.id) ?? 0) <= clock());
      if (!next) break;
      show({ sending: next.id });
      const more = await attempt(next);
      sent ||= !state.entries.some((e) => e.id === next.id);
      if (!more) break;
    }
  } finally {
    show({ sending: null });
  }
  // What the server has now is newer than what is on the screen.
  if (sent) void queryClient.invalidateQueries();
}

/** Sends what is due, then sets the clock for the rest. */
function run(): Promise<void> {
  running ??= work()
    // The phone's own storage failed. The rows are still there; the next start or the timer tries again.
    .catch(() => void (allDue = clock() + LONGEST_WAIT))
    .finally(() => {
      running = null;
      clearTimeout(timer);
      const waiting = state.entries.filter((e) => !e.problem);
      // Somebody asked while this round was ending, or could not be tried now.
      for (const e of waiting) if (clock() < Math.max(allDue, due.get(e.id) ?? 0) || !owner()) tell(e.id, () => ({ sent: false, entry: e }));
      if (!waiting.length || !owner()) return;
      const at = Math.max(allDue, Math.min(...waiting.map((e) => due.get(e.id) ?? 0)));
      timer = setTimeout(() => void run(), Math.max(0, at - clock()));
    });
  return running;
}

export const outbox = {
  get: () => state,
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => void listeners.delete(listener);
  },

  /**
   * Keeps a document on the phone, then tries to send it. Resolves once it is kept; rejects when the phone could not keep it, and then
   * nothing was sent. The same id again changes nothing (a double tap), except for one the server refused: then it is the corrected one.
   */
  async add<K extends KindName>(kind: K, item: { id: string; label: string; body: BodyOf<K> }) {
    const person = owner();
    if (!person) throw new Error("Nobody is signed in");
    if (!mayKeep(kind, item.body)) throw new Error("Patient or prescription details are not kept on the phone");
    const { db } = await database();
    await db.runAsync(
      `insert into outbox (id, person, kind, label, body, made_at) values (?, ?, ?, ?, ?, ?)
       on conflict (id) do update set label = excluded.label, body = excluded.body, problem = null where outbox.problem is not null`,
      item.id,
      person,
      kind,
      item.label,
      JSON.stringify(item.body),
      new Date().toISOString(),
    );
    await load();
    allDue = 0; // Somebody is waiting for this, so the connection is tried now.
    void run();
  },

  /** `add`, and wait for the first attempt: the server's answer, or the entry that now waits or needs attention. */
  submit<K extends KindName>(kind: K, item: { id: string; label: string; body: BodyOf<K> }): Promise<Outcome<K>> {
    return new Promise((resolve, reject) => {
      const mine = resolve as (o: Outcome<KindName>) => void;
      asking.set(item.id, [...(asking.get(item.id) ?? []), mine]);
      outbox.add(kind, item).catch((e: unknown) => {
        asking.set(item.id, (asking.get(item.id) ?? []).filter((f) => f !== mine));
        reject(e);
      });
    });
  },

  /** The person asks, or the connection is back: no more waiting. */
  async now() {
    allDue = 0;
    due.clear();
    await run();
  },

  /** Once more for one the server refused, as it is. */
  async retry(id: string) {
    const { db } = await database();
    await db.runAsync("update outbox set problem = null where id = ?", id);
    await load();
    await outbox.now();
  },

  /** The person gives it up. Not while it is on its way. */
  async remove(id: string) {
    if (state.sending === id) return;
    const { db } = await database();
    await db.runAsync("delete from outbox where id = ?", id);
    await load();
  },

  /** Another person, or the app opened: show theirs, and send. Nobody signed in: shows nothing, and keeps everything. */
  async reload() {
    allFailures = 0;
    allDue = 0;
    due.clear();
    failures.clear();
    await load();
    await run();
  },
};

export const useOutbox = () => useSyncExternalStore(outbox.subscribe, outbox.get);
