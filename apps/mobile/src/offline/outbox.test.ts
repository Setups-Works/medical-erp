import type { session as Session } from "@/api/session";
import { answer, json, keychain } from "../../tests/support/phone";
import type { KINDS as Kinds } from "./kinds";
import type { outbox as Outbox } from "./outbox";
import type { startOffline as Start } from "./start";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());

const phone = (globalThis as unknown as { mockPhone: { cipher: boolean; files: Map<string, { damaged?: boolean; db: { prepare: (sql: string) => { all: () => Record<string, unknown>[] } } }>; network: Set<(s: object) => void> } }).mockPhone;

type App = { outbox: typeof Outbox; session: typeof Session; KINDS: typeof Kinds; stop: () => void };
let app: App;
/** The app is opened. What it had in memory before is gone; what it wrote on the phone is not. */
async function openApp() {
  jest.resetModules();
  const { session } = jest.requireActual("@/api/session") as { session: typeof Session };
  const { outbox } = jest.requireActual("./outbox") as { outbox: typeof Outbox };
  const { KINDS } = jest.requireActual("./kinds") as { KINDS: typeof Kinds };
  const stop = (jest.requireActual("./start") as { startOffline: typeof Start }).startOffline();
  app = { outbox, session, KINDS, stop };
  await session.open();
  await settle();
}
const killApp = () => {
  app.stop();
  jest.clearAllTimers();
  phone.network.clear();
};
const settle = (ms = 0) => jest.advanceTimersByTimeAsync(ms);

/** A server like the real one: a document is saved once per id, and a repeat gets the first answer. */
const documents = new Map<string, unknown>();
let arrivals: string[] = [];
let weather: "fine" | "no signal" | "answer lost" | "never answers" | number | { status: number; code: string; detail: string } = "fine";
async function server(url: string, init: RequestInit): Promise<Response> {
  if (url.includes("/auth/app/refresh")) return weather === "no signal" ? Promise.reject(new TypeError("Network request failed")) : json(200, answer(2));
  if (weather === "no signal") throw new TypeError("Network request failed");
  if (typeof weather === "number") return json(weather, {});
  if (typeof weather === "object") return json(weather.status, weather);
  const body = JSON.parse(String(init.body));
  const key = new Headers(init.headers).get("Idempotency-Key")!;
  if (url.endsWith("/field-sales/visits")) expect(body.id).toBe(key);
  arrivals.push(key);
  if (!documents.has(key)) documents.set(key, body);
  if (weather === "answer lost") throw new TypeError("Network request failed");
  if (weather === "never answers") return new Promise(() => undefined);
  return json(200, { id: key, docNo: "INV/26-27/000001" });
}

const order = { customerId: "c1", visitedAt: "2027-01-02T10:00:00Z", lines: [{ itemId: "i1", qty: "10", netRate: "21.4300" }] };
const visit = (id: string, label = "Anbu Medicals") => ({ id, label, body: order });
const bill = { branchId: "b1", lines: [{ batchId: "x", itemId: "i1", qty: "2" }], payments: [{ tender: "CASH", amount: "1234567890123.4500" }] };
const waiting = () => app.outbox.get().entries.map((e) => [e.id, e.attempts, e.problem?.code]);

beforeEach(async () => {
  jest.useFakeTimers();
  keychain.clear();
  phone.files.clear();
  phone.cipher = true;
  documents.clear();
  arrivals = [];
  weather = "fine";
  globalThis.fetch = jest.fn(server) as unknown as typeof fetch;
  await openApp();
  await app.session.start(answer(1), "owner@shop.example");
  await settle();
});
afterEach(() => {
  killApp();
  jest.useRealTimers();
});

describe("one document each time", () => {
  test("two taps", async () => {
    const both = Promise.all([app.outbox.submit("bill", { id: "d1", label: "Bill", body: bill }), app.outbox.submit("bill", { id: "d1", label: "Bill", body: bill })]);
    await settle();
    expect(await both).toEqual([expect.objectContaining({ sent: true }), expect.objectContaining({ sent: true })]);
    expect(documents.size).toBe(1);
    expect(waiting()).toEqual([]);
  });

  test("the answer is lost", async () => {
    weather = "answer lost";
    const first = app.outbox.submit("visit", visit("d1"));
    await settle();
    expect(await first).toMatchObject({ sent: false, entry: { attempts: 1, problem: null } });
    weather = "fine";
    await settle(7_000);
    expect(arrivals).toEqual(["d1", "d1"]);
    expect(documents.size).toBe(1);
    expect(waiting()).toEqual([]);
  });

  test("the app is killed after the server saved, before it answered", async () => {
    weather = "never answers";
    void app.outbox.add("bill", { id: "d1", label: "Bill", body: bill });
    await settle();
    expect(app.outbox.get().sending).toBe("d1");
    killApp();
    weather = "fine";
    await openApp();
    expect(arrivals).toEqual(["d1", "d1"]);
    expect(documents.size).toBe(1);
    expect(waiting()).toEqual([]);
  });

  test("the app is killed before anything was sent", async () => {
    weather = "no signal";
    void app.outbox.add("visit", visit("d1"));
    await settle();
    killApp();
    await openApp();
    expect(waiting()).toEqual([["d1", 2, undefined]]);
    weather = "fine";
    await settle(7_000);
    expect([...documents]).toEqual([["d1", { ...order, id: "d1" }]]);
  });
});

test("amounts reach the server as the very text they were entered with", async () => {
  weather = "no signal";
  void app.outbox.add("bill", { id: "d1", label: "Bill", body: bill });
  await settle();
  killApp();
  weather = "fine";
  await openApp();
  expect(documents.get("d1")).toEqual(bill);
});

test("waits longer after each failure, sends in order, and at once when the connection is back", async () => {
  weather = "no signal";
  void app.outbox.add("visit", visit("d1"));
  await settle();
  void app.outbox.add("visit", visit("d2"));
  await settle();
  await settle(10 * 60_000);
  const tries = app.outbox.get().entries[0]!.attempts;
  expect(tries).toBeGreaterThan(4);
  expect(tries).toBeLessThan(12);
  expect(app.outbox.get().entries[1]!.attempts).toBe(0); // No use trying the second when the first got no answer.
  weather = "fine";
  phone.network.forEach((f) => f({ isConnected: true, isInternetReachable: true }));
  await settle();
  expect(arrivals).toEqual(["d1", "d2"]);
});

test("the phone's date set back does not hold anything up", async () => {
  weather = "no signal";
  void app.outbox.add("visit", visit("d1"));
  await settle();
  jest.setSystemTime(new Date("2020-01-01T00:00:00Z"));
  weather = "fine";
  await settle(7_000);
  expect(documents.size).toBe(1);
});

test("a server fault of one document does not hold up the next", async () => {
  weather = 500;
  void app.outbox.add("visit", visit("d1"));
  await settle();
  weather = "fine";
  void app.outbox.add("visit", visit("d2"));
  await settle();
  expect(arrivals).toEqual(["d2"]);
  await settle(7_000);
  expect(arrivals).toEqual(["d2", "d1"]);
});

test("what the server refuses stops and says why, also after a restart; the corrected one goes with the same id", async () => {
  weather = { status: 409, code: "FIELD_RATE_CHANGED", detail: "A rate changed since the customer saw it." };
  const first = app.outbox.submit("visit", visit("d1"));
  await settle();
  expect(await first).toMatchObject({ sent: false, entry: { problem: { code: "FIELD_RATE_CHANGED", message: "A rate changed since the customer saw it." } } });
  weather = "fine";
  killApp();
  await openApp();
  await settle(60 * 60_000);
  expect(waiting()).toEqual([["d1", 1, "FIELD_RATE_CHANGED"]]);
  expect(arrivals).toEqual([]);
  const corrected = { ...order, lines: [{ itemId: "i1", qty: "10", netRate: "22.0000" }] };
  void app.outbox.add("visit", { ...visit("d1"), body: corrected });
  await settle();
  expect([...documents]).toEqual([["d1", { ...corrected, id: "d1" }]]);
});

test("signed out with something waiting: nobody else sees or sends it, and it goes when its person is back", async () => {
  weather = "no signal";
  void app.outbox.add("visit", visit("d1"));
  await settle();
  await app.session.end();
  await settle();
  expect(app.outbox.get().entries).toEqual([]);
  weather = "fine";
  await app.session.start({ ...answer(3), user: { ...answer(3).user, id: "u2" } }, "other@shop.example");
  await settle(10 * 60_000);
  expect(app.outbox.get().entries).toEqual([]);
  expect(documents.size).toBe(0);
  await app.session.end();
  await app.session.start(answer(4), "owner@shop.example");
  await settle();
  expect([...documents.keys()]).toEqual(["d1"]);
});

test("a locked phone sends nothing until it is unlocked", async () => {
  weather = "no signal";
  void app.outbox.add("visit", visit("d1"));
  await settle();
  app.session.lock();
  weather = "fine";
  await settle(10 * 60_000);
  expect(arrivals).toEqual([]);
  app.session.unlock();
  await settle();
  expect(arrivals).toEqual(["d1"]);
});

test("removing gives it up, but not while it is on its way", async () => {
  weather = "never answers";
  void app.outbox.add("visit", visit("d1"));
  await settle();
  await app.outbox.remove("d1");
  expect(waiting()).toHaveLength(1);
  killApp();
  weather = "no signal";
  await openApp();
  await app.outbox.remove("d1");
  await settle(10 * 60_000);
  expect(waiting()).toEqual([]);
});

describe("the phone's storage", () => {
  const onDisk = () => JSON.stringify([...phone.files.values()].flatMap((f) => f.db.prepare("select * from outbox").all()));

  test("patient and prescription details are refused before anything is written", async () => {
    for (const extra of [{ customerName: "A patient" }, { prescriptionId: "p1" }, { doctorId: "dr1" }, { walkIn: { age: 40 } }]) {
      await expect(app.outbox.add("bill", { id: "d1", label: "Bill", body: { ...bill, ...extra } })).rejects.toThrow("not kept on the phone");
    }
    expect(onDisk()).toBe("[]");
    expect(documents.size).toBe(0);
  });

  test("the key is in the secure store only, and every install has its own", async () => {
    const [record] = [...keychain].filter(([k]) => k.includes("database")).map(([, v]) => JSON.parse(v));
    expect(record.key).toMatch(/^[0-9a-f]{64}$/);
    expect([...phone.files.keys()]).toEqual([record.file]);
  });

  test("in Expo Go nothing is written to the phone, and the app says so", async () => {
    killApp();
    phone.files.clear();
    phone.cipher = false;
    weather = "no signal";
    await openApp();
    void app.outbox.add("visit", visit("d1"));
    await settle();
    expect(app.outbox.get()).toMatchObject({ lasting: false, entries: [{ id: "d1" }] });
    expect(phone.files.size).toBe(0);
  });

  test("a damaged file is set aside and said, and the app goes on", async () => {
    killApp();
    phone.files.forEach((f) => (f.damaged = true));
    await openApp();
    expect(app.outbox.get()).toMatchObject({ lost: true, lasting: true });
    void app.outbox.add("visit", visit("d1"));
    await settle();
    expect(documents.size).toBe(1);
    expect(phone.files.size).toBe(2);
  });

  test("a key that can't be read now is never replaced, and nothing is sent that could not be kept", async () => {
    killApp();
    const before = new Map(keychain);
    jest.resetModules();
    const again = jest.requireMock("expo-secure-store") as { getItemAsync: jest.Mock };
    again.getItemAsync.mockImplementation(async (k: string) => {
      if (k.includes("database")) throw new Error("locked");
      return keychain.get(k) ?? null;
    });
    const { session } = jest.requireActual("@/api/session") as { session: typeof Session };
    const { outbox } = jest.requireActual("./outbox") as { outbox: typeof Outbox };
    await session.open();
    await expect(outbox.add("visit", visit("d1"))).rejects.toThrow("locked");
    expect([...keychain].filter(([k]) => k.includes("database"))).toEqual([...before].filter(([k]) => k.includes("database")));
    expect(documents.size).toBe(0);
  });
});
