import { describe, expect, it } from "vitest";
import { disclosureCredit } from "./disclosure";

const ok = { reporterName: "A. Reporter", reporterLink: "", title: "Missing rate limit", severity: "HIGH", reportedOn: "2026-11-01", fixedOn: "", published: false };

describe("disclosureCredit", () => {
  it("accepts a recorded but unpublished credit", () => {
    expect(disclosureCredit.safeParse(ok).success).toBe(true);
  });
  it("only a fixed issue can be published", () => {
    expect(disclosureCredit.safeParse({ ...ok, published: true }).success).toBe(false);
    expect(disclosureCredit.safeParse({ ...ok, published: true, fixedOn: "2026-11-20" }).success).toBe(true);
  });
  it("can't be fixed before it was reported", () => {
    expect(disclosureCredit.safeParse({ ...ok, fixedOn: "2026-10-01" }).success).toBe(false);
  });
  it("links must be https", () => {
    expect(disclosureCredit.safeParse({ ...ok, reporterLink: "http://x.test" }).success).toBe(false);
    expect(disclosureCredit.safeParse({ ...ok, reporterLink: "https://x.test/a" }).success).toBe(true);
  });
  it("limits the name and the title", () => {
    expect(disclosureCredit.safeParse({ ...ok, reporterName: "A" }).success).toBe(false);
    expect(disclosureCredit.safeParse({ ...ok, title: "ab" }).success).toBe(false);
    expect(disclosureCredit.safeParse({ ...ok, title: "x".repeat(161) }).success).toBe(false);
  });
});
