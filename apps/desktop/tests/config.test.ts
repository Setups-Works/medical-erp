import { describe, expect, it, vi } from "vitest";

vi.mock("electron", () => ({ app: { getPath: () => "/nonexistent" } }));
const { parseApiOrigin } = await import("../src/main/config");

describe("parseApiOrigin", () => {
  it("keeps only the origin of an http(s) url", () => {
    expect(parseApiOrigin("https://api.example.test/api/v1/")).toBe("https://api.example.test");
    expect(parseApiOrigin("http://localhost:8080")).toBe("http://localhost:8080");
  });
  it("rejects anything else", () => {
    for (const v of ["", "  ", "file:///etc", "javascript:alert(1)", "not a url", 5, undefined]) expect(parseApiOrigin(v)).toBeNull();
  });
});
