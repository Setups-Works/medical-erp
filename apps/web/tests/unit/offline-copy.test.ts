import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { mergeCopy, readCopy } from "@/features/offline/copy";

const api = { get: vi.fn(), post: vi.fn(), refresh: vi.fn() };
const kept = { save: vi.fn(async () => true), apply: vi.fn(async () => true) as ReturnType<typeof vi.fn> | undefined, load: vi.fn(async (): Promise<string | null> => null), clear: vi.fn() };
vi.mock("@/lib/api", () => ({ api }));
vi.mock("@/lib/desktopDevice", () => ({ deviceBridge: () => ({ device: { get: async () => ({ id: "d", name: "Counter" }) }, offline: { pending: async () => [], add: vi.fn(), remove: vi.fn() }, catalogue: kept }) }));
vi.mock("@/lib/session", () => ({ sessionStore: { get: () => ({ user: { id: "u", tenantId: "t" } }), accessToken: () => "token" } }));
vi.mock("@/stores/practice", () => ({ isPractising: () => false }));

const { loadOffline, syncNow } = await import("@/features/offline/sync");
const { offlineStore } = await import("@/features/offline/store");

const head = { tenantId: "t", userId: "u", generatedAt: "2026-12-30T10:00:00Z", refreshSeconds: 300, items: [] };
const stored = JSON.stringify({ parts: [{ no: 3, hash: "a", count: 1 }, { no: 8, hash: "b", count: 2 }], catalogue: { ...head, items: [{ id: "1" }, { id: "2" }, { id: "3" }] } });
const names = () => offlineStore.get().catalogue?.items?.map((i) => i.id);

beforeEach(async () => {
  vi.clearAllMocks();
  kept.apply = vi.fn(async () => true);
  kept.load.mockResolvedValue(stored);
  await loadOffline();
});

describe("the offline copy in parts (ADR-0033)", () => {
  it("replaces, adds and drops parts, keeping the rest", () => {
    const { parts } = readCopy(stored)!;
    const next = mergeCopy(parts, { catalogue: head, parts: [{ no: 3, hash: "", items: [] }, { no: 5, hash: "c", items: [{ id: "9" }] }] } as never);
    expect(next.catalogue.items!.map((i) => i.id)).toEqual(["9", "2", "3"]);
    expect(next.change).toMatchObject({ hashes: { 5: "c", 8: "b" }, reset: false });
    expect(JSON.parse(next.change.head)).not.toHaveProperty("items");
    expect(readCopy("{")).toBeNull();
  });

  it("sends the hashes it holds and stores only what changed", async () => {
    api.post.mockResolvedValue({ catalogue: head, parts: [{ no: 3, hash: "a2", items: [{ id: "1b" }] }] });
    await syncNow(true);
    expect(api.post.mock.calls[0]![1]).toEqual({ body: { deviceId: "d", parts: [{ no: 3, hash: "a" }, { no: 8, hash: "b" }], customersHash: "", returnsHash: "" } });
    expect(names()).toEqual(["1b", "2", "3"]);
    expect(api.get).not.toHaveBeenCalled();
    await syncNow(true);
    expect(api.post.mock.calls[1]![1].body.parts[0]).toEqual({ no: 3, hash: "a2" });
  });

  it("keeps the customers and bills it holds until their hash changes, and drops them for an older server", async () => {
    const extras = (over: object) => ({ catalogue: head, parts: [], extras: { series: [], customersHash: "c1", customers: [{ id: "x" }], returnsHash: "", returns: null, ...over } });
    api.post.mockResolvedValueOnce(extras({})).mockResolvedValueOnce(extras({ customers: null })).mockResolvedValueOnce(extras({ customersHash: "", customers: null })).mockResolvedValueOnce({ catalogue: head, parts: [] });
    await syncNow(true);
    await syncNow(true);
    expect(api.post.mock.calls[1]![1].body).toMatchObject({ customersHash: "c1", returnsHash: "" });
    expect(offlineStore.get().catalogue?.extras?.customers).toEqual([{ id: "x" }]);
    expect(JSON.parse(kept.apply!.mock.calls[1]![0].head).extras.customers).toEqual([{ id: "x" }]);
    await syncNow(true);
    expect(offlineStore.get().catalogue?.extras?.customers).toBeUndefined();
    await syncNow(true);
    expect(offlineStore.get().catalogue?.extras).toBeUndefined();
  });

  it("takes the whole copy again when the disk holds something else", async () => {
    kept.apply!.mockResolvedValueOnce(false);
    api.post.mockResolvedValueOnce({ catalogue: head, parts: [] }).mockResolvedValueOnce({ catalogue: head, parts: [{ no: 1, hash: "z", items: [{ id: "7" }] }] });
    await syncNow(true);
    expect(api.post.mock.calls[1]![1].body.parts).toEqual([]);
    expect(kept.apply!.mock.calls[1]![0]).toMatchObject({ reset: true });
    expect(names()).toEqual(["7"]);
  });

  it("falls back to the whole copy with an older server or an older desktop app", async () => {
    api.get.mockResolvedValue({ ...head, items: [{ id: "5" }] });
    api.post.mockRejectedValue(new ApiError(404, { title: "No such page" }));
    await syncNow(true);
    expect(names()).toEqual(["5"]);
    expect(kept.save).toHaveBeenCalledOnce();
    kept.apply = undefined;
    await syncNow(true);
    expect(api.post).toHaveBeenCalledOnce();
    expect(kept.save).toHaveBeenCalledTimes(2);
  });

  it("claims nothing when the computer could not store it", async () => {
    kept.apply!.mockResolvedValue(false);
    api.post.mockResolvedValue({ catalogue: head, parts: [{ no: 1, hash: "z", items: [{ id: "7" }] }] });
    await syncNow(true);
    expect(names()).toEqual(["1", "2", "3"]);
  });
});
