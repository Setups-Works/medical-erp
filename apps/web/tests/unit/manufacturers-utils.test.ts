import { describe, expect, it } from "vitest";
import { manufacturerForm } from "@marunthagam/validation";
import { companyRoleText, companyUsageText, emptyManufacturerForm, formToManufacturerRequest, manufacturerToForm } from "@/features/catalog/utils";

const parse = (patch: Partial<typeof emptyManufacturerForm>) => manufacturerForm.safeParse({ ...emptyManufacturerForm, name: "Alpha", ...patch });

describe("manufacturer master helpers", () => {
  it("names the role and the usage", () => {
    expect(companyRoleText({ manufacturer: true, marketer: false })).toBe("Manufacturer");
    expect(companyRoleText({ manufacturer: false, marketer: true })).toBe("Marketer");
    expect(companyRoleText({ manufacturer: true, marketer: true })).toBe("Manufacturer and marketer");
    expect(companyUsageText({ brandCount: 1, itemCount: 12 })).toBe("1 brand · 12 medicines");
    expect(companyUsageText({ brandCount: 0, itemCount: 0 })).toBe("No brands or medicines yet");
  });

  it("sends blank text as left out and keeps the roles", () => {
    expect(formToManufacturerRequest({ ...emptyManufacturerForm, name: " Alpha ", marketer: true, gstin: "", phone: "9876543210" } as Parameters<typeof formToManufacturerRequest>[0])).toEqual({
      name: "Alpha",
      manufacturer: true,
      marketer: true,
      gstin: undefined,
      contactPerson: undefined,
      phone: "9876543210",
      email: undefined,
      address: undefined,
      active: true,
    });
    expect(manufacturerToForm({ name: "Alpha", manufacturer: false, marketer: true, active: false, version: 0 })).toMatchObject({ name: "Alpha", manufacturer: false, marketer: true, gstin: "", active: false });
  });
});

describe("manufacturer form (same rules as the API)", () => {
  it("needs a name and at least one role", () => {
    expect(parse({ name: "  " }).success).toBe(false);
    expect(parse({ manufacturer: false, marketer: false }).error?.issues[0]?.message).toBe("Choose whether it makes medicines, sells them, or both.");
    expect(parse({ manufacturer: false, marketer: true }).success).toBe(true);
  });

  it("checks the GSTIN shape and check character but allows blank; upper-cases it", () => {
    expect(parse({ gstin: "" }).success).toBe(true);
    const ok = parse({ gstin: " 33abcde1234f1z7 " });
    expect(ok.success && ok.data.gstin).toBe("33ABCDE1234F1Z7");
    expect(parse({ gstin: "NOTAGSTIN" }).success).toBe(false);
    expect(parse({ gstin: "33ABCDE1234F1Z8" }).error?.issues[0]?.message).toBe("This GSTIN has a typing mistake: the last character doesn't match.");
  });

  it("checks the mobile number (strips +91 and spaces) and the email", () => {
    const ok = parse({ phone: "+91 98765-43210" });
    expect(ok.success && ok.data.phone).toBe("9876543210");
    expect(parse({ phone: "12345" }).success).toBe(false);
    expect(parse({ email: "sales@alpha.example" }).success).toBe(true);
    expect(parse({ email: "not-an-email" }).success).toBe(false);
    expect(parse({ address: "x".repeat(301) }).success).toBe(false);
  });
});
