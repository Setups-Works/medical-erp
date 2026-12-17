import { describe, expect, it } from "vitest";
import { auditStreamForm } from "../src/auditStream";

describe("auditStreamForm", () => {
  it("accepts a name and a web address", () => {
    expect(auditStreamForm.safeParse({ label: " SIEM ", url: "https://siem.example.com/hooks/meno" })).toMatchObject({ success: true, data: { label: "SIEM" } });
  });
  it("asks for a name and an address", () => {
    const r = auditStreamForm.safeParse({ label: " ", url: "" });
    expect(r.success).toBe(false);
  });
  it("refuses an address that isn't a web address", () => {
    expect(auditStreamForm.safeParse({ label: "x", url: "siem.example.com" }).success).toBe(false);
    expect(auditStreamForm.safeParse({ label: "x", url: "ftp://siem.example.com" }).success).toBe(false);
    expect(auditStreamForm.safeParse({ label: "x", url: "https://a b.com" }).success).toBe(false);
  });
  it("keeps names and addresses within the API's lengths", () => {
    expect(auditStreamForm.safeParse({ label: "a".repeat(81), url: "https://a.com" }).success).toBe(false);
    expect(auditStreamForm.safeParse({ label: "a", url: "https://a.com/" + "b".repeat(500) }).success).toBe(false);
  });
});
