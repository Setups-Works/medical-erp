import { describe, expect, it } from "vitest";
import { hoursText, parseHours, storePageForm } from "@marunthagam/validation";
import { orderLink } from "@/features/branches/storePage";

describe("store page", () => {
  it("reads and writes opening hours", () => {
    expect(parseHours(2, "09:00-13:00, 17:00 to 21:00")).toEqual([{ day: 2, opens: "09:00", closes: "13:00" }, { day: 2, opens: "17:00", closes: "21:00" }]);
    expect(parseHours(1, "")).toEqual([]);
    expect(hoursText(parseHours(1, "24 hours") ?? [])).toBe("24 hours");
    expect(parseHours(1, "9 to 5")).toBeNull();
  });
  it("checks the form", () => {
    const ok = { slug: "sample-medicals", published: true, about: "", whatsapp: "", days: Array.from({ length: 7 }, () => ({ text: "" })) };
    expect(storePageForm.safeParse(ok).success).toBe(true);
    expect(storePageForm.safeParse({ ...ok, slug: "Sample Medicals" }).success).toBe(false);
    expect(storePageForm.safeParse({ ...ok, days: ok.days.map(() => ({ text: "morning" })) }).success).toBe(false);
  });
  it("puts the order in the WhatsApp message", () => {
    expect(orderLink("+919876543210", " Sample tablets ")).toBe("https://wa.me/919876543210?text=Order%3A%20Sample%20tablets");
  });
});
