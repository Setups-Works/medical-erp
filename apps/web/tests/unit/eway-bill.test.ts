import { describe, expect, it } from "vitest";
import { ewayCancelFor, ewayGeneratedFor, ewayPartBFor } from "@marunthagam/validation";
import { ewayStatus } from "@/features/ewayBills/utils";

const opts = { today: "2026-12-23", invoiceDate: "2026-12-20" };
const road = { transportMode: "ROAD", vehicleNo: "TN 09 AB 1234", distanceKm: "250" };
const issues = (r: { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } }) => (r.success ? [] : (r.error?.issues ?? []).map((i) => `${String(i.path[0])}: ${i.message}`));

describe("e-way bill Part B", () => {
  const schema = ewayPartBFor(opts);

  it("accepts a road bill with a vehicle, or with only a transporter GSTIN", () => {
    expect(schema.safeParse(road).success).toBe(true);
    expect(schema.safeParse({ transportMode: "ROAD", transporterGstin: "33ABCDE1234F1Z7", distanceKm: "10" }).success).toBe(true);
  });

  it("needs a vehicle or transporter by road, and a document by rail, air or ship", () => {
    expect(issues(schema.safeParse({ transportMode: "ROAD", distanceKm: "10" }))).toEqual(["vehicleNo: By road, give the vehicle number or the transporter's GSTIN."]);
    expect(issues(schema.safeParse({ transportMode: "RAIL", distanceKm: "10" }))[0]).toContain("transDocNo");
    expect(schema.safeParse({ transportMode: "RAIL", transDocNo: "RR-1", transDocDate: "2026-12-21", distanceKm: "10" }).success).toBe(true);
  });

  it("keeps the distance between 1 and 4000 km as a whole number", () => {
    for (const bad of ["0", "4001", "12.5", "", "-3"]) expect(schema.safeParse({ ...road, distanceKm: bad }).success).toBe(false);
    for (const good of ["1", "4000"]) expect(schema.safeParse({ ...road, distanceKm: good }).success).toBe(true);
  });

  it("checks the vehicle number, the GSTIN and the document date", () => {
    expect(schema.safeParse({ ...road, vehicleNo: "!!" }).success).toBe(false);
    expect(schema.safeParse({ ...road, transporterGstin: "123" }).success).toBe(false);
    expect(schema.safeParse({ ...road, transDocNo: "LR1" }).success).toBe(false);
    expect(schema.safeParse({ ...road, transDocNo: "LR1", transDocDate: "2026-12-19" }).success).toBe(false);
    expect(schema.safeParse({ ...road, transDocNo: "LR1", transDocDate: "2026-12-24" }).success).toBe(false);
    expect(schema.safeParse({ ...road, transDocNo: "LR1", transDocDate: "2026-12-22" }).success).toBe(true);
  });
});

describe("recording the portal's number", () => {
  const schema = ewayGeneratedFor(opts);
  const ok = { ewbNo: "1234 5678 9012", generatedOn: "2026-12-22", validUntil: "2026-12-24" };

  it("takes 12 digits, spaces allowed", () => {
    expect(schema.safeParse(ok).success).toBe(true);
    expect(schema.safeParse({ ...ok, ewbNo: "12345" }).success).toBe(false);
  });

  it("keeps the dates in order and not in the future", () => {
    expect(schema.safeParse({ ...ok, generatedOn: "2026-12-24" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, generatedOn: "2026-12-19" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, validUntil: "2026-12-21" }).success).toBe(false);
  });
});

describe("cancelling and status labels", () => {
  it("needs a reason within the limit", () => {
    expect(ewayCancelFor(10).safeParse({ reason: "  " }).success).toBe(false);
    expect(ewayCancelFor(10).safeParse({ reason: "x".repeat(11) }).success).toBe(false);
    expect(ewayCancelFor(10).safeParse({ reason: "Not moved" }).success).toBe(true);
  });

  it("names every status and tolerates an unknown one", () => {
    expect(ewayStatus("TO_PREPARE").label).toBe("To prepare");
    expect(ewayStatus("GENERATED").tint).toBe("green");
    expect(ewayStatus("WEIRD").label).toBe("WEIRD");
  });
});
