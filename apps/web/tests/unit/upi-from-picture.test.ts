import { describe, expect, it } from "vitest";
import { upiFor } from "@/features/pos/upiFromPicture";

describe("the UPI text read from a Razorpay poster (POS-08)", () => {
  const upi = "upi://pay?pa=synthetic@rzp&pn=Synthetic&am=41.00&cu=INR";
  it("is used only when it asks for exactly the bill's amount", () => {
    expect(upiFor(upi, "41.0000")).toBe(upi);
    expect(upiFor(upi, "41.01")).toBeNull();
    expect(upiFor("upi://pay?pa=synthetic@rzp", "41.00")).toBeNull();
    expect(upiFor("upi://pay?pa=synthetic@rzp&am=abc", "41.00")).toBeNull();
  });
  it("is not used when it is anything but a UPI payment", () => {
    expect(upiFor("https://rzp.io/i/abc?am=41.00", "41.00")).toBeNull();
    expect(upiFor(undefined, "41.00")).toBeNull();
  });
});
