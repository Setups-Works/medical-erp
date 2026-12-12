import { describe, expect, it } from "vitest";
import { companyProfileForm } from "../src/companyProfile";

const ok = {
  businessName: "Sample Pharmacy",
  businessType: "RETAIL",
  branchCount: "ONE",
  catalogueSize: "UNDER_2000",
  currentSoftware: "NONE",
  language: "EN",
  legalName: "Sample Medicals Pvt Ltd",
  tradeName: "",
  addressLine1: "1 Test Street",
  addressLine2: "",
  pin: "600001",
  city: "Chennai",
  district: "",
  phone: "",
  email: "",
};

describe("companyProfileForm", () => {
  it("accepts a complete profile with the optional fields empty", () => {
    expect(companyProfileForm.safeParse(ok).success).toBe(true);
  });

  it("trims names, strips +91 from the phone and lower-cases the email", () => {
    const r = companyProfileForm.parse({ ...ok, businessName: "  Sample  ", phone: "+91 98765-43210", email: " Shop@Example.TEST " });
    expect(r.businessName).toBe("Sample");
    expect(r.phone).toBe("9876543210");
    expect(r.email).toBe("shop@example.test");
  });

  it("refuses what the API and database refuse", () => {
    const bad: Record<string, string>[] = [
      { businessName: "   " },
      { businessName: "x".repeat(201) },
      { legalName: "" },
      { legalName: "a\u0007b" },
      { addressLine1: "" },
      { pin: "012345" },
      { pin: "12345" },
      { city: "" },
      { phone: "12345" },
      { phone: "5876543210" },
      { email: "not-an-email" },
      { businessType: "" },
      { language: "" },
    ];
    for (const b of bad) expect(companyProfileForm.safeParse({ ...ok, ...b }).success, JSON.stringify(b)).toBe(false);
  });

  it("allows the limits exactly", () => {
    expect(companyProfileForm.safeParse({ ...ok, businessName: "x".repeat(200), city: "y".repeat(100) }).success).toBe(true);
  });
});
