import { describe, expect, it } from "vitest";
import publicApi from "../../../../backend/marunthagam-api/src/main/resources/developer/public-api.json";
import { callExample, callsOf, searchCalls, type PublicApi } from "@/features/developer/openApi";

const calls = callsOf(publicApi as unknown as PublicApi);

describe("the public API description", () => {
  it("gives every call a name, a scope and an answer", () => {
    expect(calls.length).toBeGreaterThan(30);
    expect(calls.filter((c) => !c.summary || !c.scopes.length)).toEqual([]);
    expect(calls.filter((c) => c.method === "GET" && !c.answer.length).map((c) => c.id)).toEqual([]);
  });
  it("lets every write be repeated safely", () => {
    expect(calls.filter((c) => c.method !== "GET" && !c.parameters.some((p) => p.name === "Idempotency-Key"))).toEqual([]);
  });
  it("finds a call by words and shows how to make it", () => {
    const add = searchCalls(calls, "post items add medicine")[0];
    expect(add?.path).toBe("/api/v1/items");
    expect(add?.body.some((f) => f.name === "name" && f.required)).toBe(true);
    expect(callExample("https://x.test", add!)).toContain("Idempotency-Key");
  });
});
