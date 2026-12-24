import { describe, expect, it } from "vitest";
import { addressList, apiKeyForm } from "@marunthagam/validation";
import { tokenExample } from "@/features/developer/utils";

const ok = { name: "Web shop", scopes: ["items.read"], requestsPerMinute: "60", allowedIps: "", expiresOn: "" };

describe("API key form", () => {
  it("reads addresses from lines and commas", () => {
    expect(addressList("203.0.113.7,\n 203.0.113.0/24 ")).toEqual(["203.0.113.7", "203.0.113.0/24"]);
  });
  it("refuses host names, no access and too many calls", () => {
    const form = apiKeyForm(600);
    expect(form.safeParse(ok).success).toBe(true);
    expect(form.safeParse({ ...ok, allowedIps: "2001:db8::/32" }).success).toBe(true);
    expect(form.safeParse({ ...ok, allowedIps: "example.com" }).success).toBe(false);
    expect(form.safeParse({ ...ok, scopes: [] }).success).toBe(false);
    expect(form.safeParse({ ...ok, requestsPerMinute: "601" }).success).toBe(false);
  });
  it("never puts a secret in the example", () => {
    expect(tokenExample("https://x.test", "meno_1", "/api/v1/items")).toContain("meno_1:YOUR_SECRET");
  });
});
