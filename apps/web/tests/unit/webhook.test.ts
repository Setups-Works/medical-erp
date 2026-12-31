import { describe, expect, it } from "vitest";
import { webhookForm } from "@marunthagam/validation";
import { messageExample } from "@/features/developer/utils";

const ok = { name: "Web shop", url: "https://shop.example.com/hooks", events: ["bill.posted"], enabled: true };

describe("webhook form", () => {
  it("needs a name, a web address and something to send", () => {
    expect(webhookForm.safeParse(ok).success).toBe(true);
    expect(webhookForm.safeParse({ ...ok, name: " " }).success).toBe(false);
    expect(webhookForm.safeParse({ ...ok, url: "shop.example.com" }).success).toBe(false);
    expect(webhookForm.safeParse({ ...ok, events: [] }).success).toBe(false);
  });
  it("shows the path of the record in the example", () => {
    expect(messageExample("bill.posted", "/api/v1/sales/invoices/{id}")).toContain("/api/v1/sales/invoices/<record id>");
  });
});
