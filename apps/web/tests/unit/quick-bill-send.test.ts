import { ApiError } from "@marunthagam/api-client";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { enqueue, queuedFor } from "@/features/quickBill/queue";
import { sendQueuedBills } from "@/features/quickBill/send";

vi.mock("@/lib/api", () => ({ api: { post: vi.fn() } }));
vi.mock("@/lib/session", () => ({ sessionStore: { get: () => ({ user: { id: "u1", tenantId: "t1" } }) } }));

const who = { id: "u1", tenantId: "t1" };
const bill = (key: string, queuedAt = new Date().toISOString()) => ({ key, userId: "u1", tenantId: "t1", queuedAt, total: "112.00", body: { lines: [{ itemId: "i", batchId: "b", qty: "1" }] } });
const answer = (status: number) => new ApiError(status, { detail: "Only 1 left." });
const post = vi.mocked(api.post);

beforeEach(() => {
  const store = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => store.set(k, v), removeItem: (k: string) => store.delete(k) });
  vi.stubGlobal("window", {});
  post.mockReset();
});

describe("sending bills kept on the phone", () => {
  it("uses the bill's own key and stops while the server doesn't answer", async () => {
    enqueue(bill("k1"));
    enqueue(bill("k2"));
    post.mockRejectedValue(answer(503));
    expect(await sendQueuedBills()).toBe(0);
    expect(post).toHaveBeenCalledTimes(1);
    expect(post.mock.calls[0]![1]).toMatchObject({ idempotencyKey: "k1" });
    expect(queuedFor(who).map((b) => b.problem)).toEqual([undefined, undefined]);
  });

  it("keeps a refused bill with the reason and goes on to the next", async () => {
    enqueue(bill("k1"));
    enqueue(bill("k2"));
    post.mockRejectedValueOnce(answer(422)).mockResolvedValue({} as never);
    expect(await sendQueuedBills()).toBe(1);
    expect(queuedFor(who)).toHaveLength(1);
    expect(queuedFor(who)[0]!.problem).toBeTruthy();
    // Not sent again on its own.
    expect(await sendQueuedBills()).toBe(0);
    expect(post).toHaveBeenCalledTimes(2);
  });

  it("sends a bill of an earlier day only when a person asks for it", async () => {
    enqueue(bill("old", "2020-01-01T00:00:00Z"));
    post.mockResolvedValue({} as never);
    expect(await sendQueuedBills()).toBe(0);
    expect(await sendQueuedBills("old")).toBe(1);
    expect(queuedFor(who)).toEqual([]);
  });
});
