import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AlertWatch, type Call } from "../src/main/alertWatch";

const inbox = (...ids: string[]) => ({ status: 200, body: { items: ids.map((id) => ({ id, title: `Alert ${id}` })) } });
const session = { status: 200, body: { accessToken: "t" } };

describe("alerts while no window is open (NTF-01)", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  function watch(answers: { status: number; body: unknown }[]) {
    const call = vi.fn<Call>(async () => answers.shift() ?? { status: 500, body: null });
    const told: string[] = [];
    const ended = vi.fn();
    return { call, told, ended, w: new AlertWatch(call, (t) => told.push(t), ended, 60_000, 5_000) };
  }

  it("announces only what arrived after the window closed", async () => {
    const { w, told, call } = watch([session, inbox("1"), inbox("1", "2"), inbox("1", "2", "3", "4"), inbox("4")]);
    w.start();
    await vi.advanceTimersByTimeAsync(5_000);
    expect(told).toEqual([]);
    await vi.advanceTimersByTimeAsync(60_000);
    expect(told).toEqual(["Alert 2"]);
    await vi.advanceTimersByTimeAsync(120_000);
    expect(told).toEqual(["Alert 2", "2 new alerts"]);
    expect(call.mock.calls[0]).toEqual(["POST", "/api/v1/auth/refresh", null]);
    expect(call.mock.calls.filter((c) => c[0] === "POST")).toHaveLength(1);
  });

  it("renews an ended token, and stops when nobody is signed in", async () => {
    const { w, ended } = watch([session, inbox(), { status: 401, body: null }, session, inbox("9"), { status: 401, body: null }, { status: 401, body: null }]);
    w.start();
    await vi.advanceTimersByTimeAsync(65_000);
    expect(ended).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(60_000);
    expect(ended).toHaveBeenCalledOnce();
    expect(w.running).toBe(false);
  });

  it("tries again after no answer, and never looks once stopped", async () => {
    const { w, call } = watch([]);
    call.mockRejectedValueOnce(new Error("offline"));
    w.start();
    await vi.advanceTimersByTimeAsync(5_000);
    expect(w.running).toBe(true);
    await w.stop();
    await vi.advanceTimersByTimeAsync(600_000);
    expect(call).toHaveBeenCalledOnce();
  });

  it("lets a look under way finish before a window may load", async () => {
    let answer: (v: typeof session) => void = () => undefined;
    const w = new AlertWatch(() => new Promise((r) => (answer = r as typeof answer)), () => undefined, () => undefined, 60_000, 0);
    w.start();
    await vi.advanceTimersByTimeAsync(1);
    let stopped = false;
    const stop = w.stop().then(() => (stopped = true));
    await vi.advanceTimersByTimeAsync(10);
    expect(stopped).toBe(false);
    answer({ status: 401, body: null } as never);
    await stop;
    expect(stopped).toBe(true);
  });
});
