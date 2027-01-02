import { json } from "../../tests/support/phone";
import { ApiError } from "@marunthagam/api-client";
import { arrivedBefore, sendEntry } from "./kinds";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
beforeEach(() => {
  server.mockReset();
  globalThis.fetch = server as unknown as typeof fetch;
});
const stale = new ApiError(409, { code: "COMMON_VERSION_CONFLICT" });
const writes = () => server.mock.calls.filter(([, i]) => i.method !== "GET").map(([, i]) => [new Headers(i.headers).get("If-Match"), new Headers(i.headers).get("Idempotency-Key"), JSON.parse(String(i.body))]);

describe("counted stock", () => {
  const body = { countId: "k1", version: 3, entries: [{ lineId: "l1", countedQty: "12", seen: undefined }, { lineId: "l2", countedQty: "4.5", seen: "4" }] };
  const now = (version: number, l1?: string, l2?: string) => server.mockResolvedValueOnce(json(200, { id: "k1", version, lines: [{ id: "l1", countedQty: l1 }, { id: "l2", countedQty: l2 }] }));

  test("is sent with the version it was counted on, without the phone's own notes", async () => {
    now(4);
    await sendEntry("count", body, "d1");
    expect(writes()).toEqual([['"3"', "d1", { entries: [{ lineId: "l1", countedQty: "12" }, { lineId: "l2", countedQty: "4.5" }] }]]);
  });
  test("the numbers are there already: only the answer was lost", async () => {
    now(4, "12.000", "4.500");
    expect(await arrivedBefore("count", body, "d1", stale)).toMatchObject({ version: 4 });
    expect(writes()).toEqual([]);
  });
  test("another shelf was counted meanwhile: sent on the new version", async () => {
    now(7, undefined, "4.000");
    now(8, "12.000", "4.500");
    expect(await arrivedBefore("count", body, "d1", stale)).toMatchObject({ version: 8 });
    expect(writes()[0]![0]).toBe('"7"');
  });
  test("somebody else counted the same line: a person decides", async () => {
    now(7, "11", "4");
    expect(await arrivedBefore("count", body, "d1", stale)).toBeNull();
    expect(writes()).toEqual([]);
  });
});

describe("a delivery", () => {
  const body = { challanId: "c1", version: 2, receivedBy: "Anbu " };
  const now = (status: string, version: number, receivedBy?: string) => server.mockResolvedValueOnce(json(200, { id: "c1", status, version, receivedBy }));

  test("delivered to the same person: only the answer was lost", async () => {
    now("DELIVERED", 3, "Anbu");
    expect(await arrivedBefore("delivery", body, "d1", stale)).toMatchObject({ status: "DELIVERED" });
    expect(writes()).toEqual([]);
  });
  test("delivered to somebody else, or cancelled: a person decides", async () => {
    now("DELIVERED", 3, "Kumar");
    expect(await arrivedBefore("delivery", body, "d1", stale)).toBeNull();
    now("CANCELLED", 3);
    expect(await arrivedBefore("delivery", body, "d1", stale)).toBeNull();
  });
  test("billed in the office meanwhile: still delivered", async () => {
    now("DISPATCHED", 3);
    now("DELIVERED", 4, "Anbu");
    expect(await arrivedBefore("delivery", body, "d1", stale)).toMatchObject({ version: 4 });
    expect(writes()[0]![0]).toBe('"3"');
  });
});

test("a refusal for another reason stays a refusal, and nothing more is asked", async () => {
  expect(await arrivedBefore("delivery", { challanId: "c1", version: 2, receivedBy: "A" }, "d1", new ApiError(403, {}))).toBeNull();
  expect(await arrivedBefore("visit", {}, "d1", stale)).toBeNull();
  expect(server).not.toHaveBeenCalled();
});
