import { describe, expect, it } from "vitest";
import { fastMovingPeriod } from "@marunthagam/validation";

describe("fast-moving period (ANX-02)", () => {
  const schema = fastMovingPeriod("2026-12-22");
  it("both ends are optional, in order and not in the future", () => {
    expect(schema.safeParse({ from: "", to: "" }).success).toBe(true);
    expect(schema.safeParse({ from: "2026-12-01", to: "2026-12-22" }).success).toBe(true);
    expect(schema.safeParse({ from: "2026-12-10", to: "2026-12-01" }).success).toBe(false);
    expect(schema.safeParse({ from: "", to: "2026-12-23" }).success).toBe(false);
    expect(schema.safeParse({ from: "2026-12-23", to: "" }).success).toBe(false);
    expect(schema.safeParse({ from: "yesterday", to: "" }).success).toBe(false);
  });
});
