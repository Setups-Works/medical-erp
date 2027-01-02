import * as SecureStore from "expo-secure-store";
import { answer, json, keychain } from "../../tests/support/phone";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());

type Loaded = { session: typeof import("./session").session; api: typeof import("./client").api };
/** Closing and opening the app: the code starts again, only the secure store stays. */
function openApp(): Loaded {
  let app!: Loaded;
  jest.isolateModules(() => {
    // eslint-disable-next-line @typescript-eslint/no-require-imports
    app = { session: require("./session").session, api: require("./client").api } as Loaded;
  });
  return app;
}

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
const calls = (end: string) => server.mock.calls.filter(([url]) => url.endsWith(end));
const sentToken = (call: [string, RequestInit] | undefined) => (JSON.parse(String(call?.[1].body)) as { refreshToken: string }).refreshToken;
const authorization = (init: RequestInit) => new Headers(init.headers).get("Authorization");

beforeEach(() => {
  keychain.clear();
  server.mockReset();
  globalThis.fetch = server as unknown as typeof fetch;
});
afterEach(() => jest.restoreAllMocks());

/** Accepts `refresh-n` once and answers with n + 1, as the server does. */
function rotatingServer(idleMinutes = 0) {
  let live = 1;
  server.mockImplementation(async (url, init) => {
    if (url.endsWith("/app/refresh")) {
      if (sentToken([url, init]) !== `refresh-${live}`) return json(401, { code: "AUTH_REFRESH_REUSED", detail: "Session expired. Please sign in again." });
      live += 1;
      return json(200, answer(live, idleMinutes));
    }
    return authorization(init) === `Bearer access-${live}` ? json(200, { ok: true }) : json(401, { code: "AUTH_TOKEN_INVALID" });
  });
}

test("closing and opening the app keeps the session, through several rotations", async () => {
  rotatingServer();
  const first = openApp();
  await first.session.open();
  expect(first.session.get().status).toBe("signedOut");
  await first.session.start(answer(1), "owner@shop.example");

  for (let n = 2; n < 5; n += 1) {
    const app = openApp();
    await app.session.open();
    expect(app.session.get()).toMatchObject({ status: "signedIn", person: { fullName: "Test Owner" } });
    await app.api.refresh();
    await app.api.get("/api/v1/auth/me");
    expect(JSON.parse([...keychain.values()][0]!)).toMatchObject({ refreshToken: `refresh-${n}` });
  }
});

test("only the refresh token is saved, for this phone only, and nothing reaches the logs", async () => {
  const logs = (["log", "info", "warn", "error", "debug"] as const).map((k) => jest.spyOn(console, k).mockImplementation(() => undefined));
  rotatingServer();
  const { session, api } = openApp();
  await session.start(answer(1), "owner@shop.example");
  await api.refresh();
  expect([...keychain.values()].join()).not.toContain("access-");
  for (const [, , options] of jest.mocked(SecureStore.setItemAsync).mock.calls) expect(options).toEqual({ keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY });
  expect(JSON.stringify(session.get())).not.toMatch(/access-|refresh-/);
  expect(logs.flatMap((l) => l.mock.calls).join()).not.toMatch(/access-|refresh-/);
});

test("many calls at once renew the session once", async () => {
  rotatingServer();
  const { session, api } = openApp();
  await session.start({ ...answer(1), accessToken: "expired" }, "owner@shop.example");
  await Promise.all([1, 2, 3, 4].map(() => api.get("/api/v1/auth/me")));
  expect(calls("/app/refresh")).toHaveLength(1);
});

test("a session ended elsewhere signs this phone out; no signal does not", async () => {
  const { session, api } = openApp();
  await session.start(answer(1), "owner@shop.example");
  server.mockRejectedValueOnce(new TypeError("Network request failed"));
  await api.refresh();
  expect(session.get().status).toBe("signedIn");
  server.mockResolvedValueOnce(json(503));
  await api.refresh();
  server.mockResolvedValueOnce(json(429, { code: "COMMON_RATE_LIMITED" }));
  await api.refresh();
  expect(session.get().status).toBe("signedIn");
  expect(keychain.size).toBe(1);

  server.mockResolvedValueOnce(json(401, { code: "AUTH_REFRESH_INVALID", detail: "Session expired. Please sign in again." }));
  await api.refresh();
  await Promise.resolve();
  expect(session.get()).toMatchObject({ status: "signedOut", notice: "Session expired. Please sign in again." });
  const again = openApp();
  await again.session.open();
  expect(again.session.get().status).toBe("signedOut");
});

test("an answer that arrives after signing out does not sign the person in again", async () => {
  const { session, api } = openApp();
  await session.start(answer(1), "owner@shop.example");
  let reply: (r: Response) => void = () => undefined;
  server.mockReturnValueOnce(new Promise((r) => (reply = r)));
  const renewing = api.refresh();
  await session.end();
  reply(json(200, answer(2)));
  await renewing;
  expect(session.get().status).toBe("signedOut");
  expect(keychain.size).toBe(0);
});

test("locks after the business's idle time, and a locked app sends nothing", async () => {
  const t0 = Date.now();
  const { session, api } = openApp();
  await session.start(answer(1, 10), "owner@shop.example", t0);
  session.checkIdle(t0 + 9 * 60_000);
  expect(session.get().status).toBe("signedIn");
  expect(session.touched(t0 + 9 * 60_000)).toBe(true); // at work, so renew well before the server's own limit
  session.checkIdle(t0 + 18 * 60_000);
  expect(session.get().status).toBe("signedIn");
  session.checkIdle(t0 + 19 * 60_000);
  expect(session.get().status).toBe("locked");
  expect(session.accessToken()).toBeNull();
  expect(await api.refresh()).toBeNull();
  expect(server).not.toHaveBeenCalled();
});

test("no idle limit means no lock", async () => {
  const { session } = openApp();
  await session.start(answer(1, 0), "owner@shop.example", 0);
  session.checkIdle(Date.now());
  expect(session.get().status).toBe("signedIn");
});

test("opens locked when the person chose fingerprint, or was away too long", async () => {
  const first = openApp();
  await first.session.start(answer(1), "owner@shop.example");
  first.session.setBiometrics(true);
  const second = openApp();
  await second.session.open();
  expect(second.session.get()).toMatchObject({ status: "locked", biometrics: true });
  second.session.unlock();
  expect(second.session.get().status).toBe("signedIn");

  const t0 = Date.now();
  await second.session.start(answer(2, 10), "owner@shop.example", t0);
  second.session.setBiometrics(false);
  second.session.rest();
  const third = openApp();
  await third.session.open(t0 + 11 * 60_000);
  expect(third.session.get().status).toBe("locked");
});

test("a token rotated while the phone locks is kept, and the app stays locked", async () => {
  const { session, api } = openApp();
  await session.start(answer(1), "owner@shop.example");
  let reply: (r: Response) => void = () => undefined;
  server.mockReturnValueOnce(new Promise((r) => (reply = r)));
  const renewing = api.refresh();
  session.lock();
  reply(json(200, answer(2)));
  await renewing;
  expect(session.get().status).toBe("locked");
  expect(session.accessToken()).toBeNull();
  expect(session.refreshTokenToEnd()).toBe("refresh-2");
});

test("a store that can't be read means signing in again, not a crash", async () => {
  keychain.set("marunthagam.session.local", "not json");
  const { session } = openApp();
  await session.open();
  expect(session.get().status).toBe("signedOut");
  expect(keychain.size).toBe(0);
});

test("the chosen branch goes with each call and is remembered", async () => {
  rotatingServer();
  const { session, api } = openApp();
  await session.start(answer(1), "owner@shop.example");
  session.setBranch("b1");
  await api.get("/api/v1/auth/me");
  expect(new Headers(server.mock.calls[0]![1].headers).get("X-Branch-Id")).toBe("b1");
  const again = openApp();
  await again.session.open();
  expect(again.session.branchId()).toBe("b1");
});
