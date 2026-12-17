import { describe, expect, it } from "vitest";
import { expiryMark, formToPharmacistRequest, pharmacistRegistration, pharmacistSearchTerm, pharmacistTabCounts, pharmacistToForm, pharmacistWorksAt } from "@/features/compliance/pharmacists";

const pharmacist = { id: "1", name: "Test Priya", regNo: "TNPC 1001", councilState: "33", councilStateName: "Tamil Nadu", status: "ACTIVE", version: 0 };

describe("pharmacist details helpers (CMP-04)", () => {
  it("searches only from the minimum length", () => {
    expect(pharmacistSearchTerm(" a ", 2)).toBeUndefined();
    expect(pharmacistSearchTerm(" pr ", 2)).toBe("pr");
  });

  it("describes a pharmacist", () => {
    expect(pharmacistRegistration(pharmacist)).toBe("TNPC 1001 · Tamil Nadu");
    expect(pharmacistWorksAt(pharmacist)).toBe("All branches");
    expect(pharmacistWorksAt({ ...pharmacist, branchId: "b", branchName: "Main shop" })).toBe("Main shop");
  });

  it("marks expiry in words, from the configured window", () => {
    expect(expiryMark(pharmacist, 60)).toBeNull();
    expect(expiryMark({ ...pharmacist, expiry: "EXPIRED" }, 60)).toEqual({ text: "Expired", tint: "red" });
    expect(expiryMark({ ...pharmacist, expiry: "EXPIRING" }, 45)).toEqual({ text: "Expires within 45 days", tint: "amber" });
  });

  it("counts the tabs", () => {
    expect(pharmacistTabCounts({ active: 3, inactive: 2 })).toEqual({ ACTIVE: 3, INACTIVE: 2, ALL: 5 });
    expect(pharmacistTabCounts(undefined)).toEqual({ ACTIVE: 0, INACTIVE: 0, ALL: 0 });
  });

  it("leaves empty optional fields out of the request, and reads inactive back", () => {
    const body = formToPharmacistRequest({ ...pharmacistToForm(pharmacist), qualification: "", phone: "", branchId: "", validUntil: "", notes: "" });
    expect(JSON.parse(JSON.stringify(body))).toEqual({ name: "Test Priya", regNo: "TNPC 1001", councilState: "33", active: true });
    expect(pharmacistToForm({ ...pharmacist, status: "INACTIVE" }).active).toBe(false);
  });
});
