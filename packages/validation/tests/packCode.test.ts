import { describe, expect, it } from "vitest";
import { createScanGate, parseScan } from "../src/packCode";

const GS = String.fromCharCode(29);

describe("a pack code", () => {
  it("gives product, batch and expiry, whatever else the maker put between them", () => {
    const all = { codes: ["08901234567894", "8901234567894"], batchNo: "B12", expiryMonth: "2028-07" };
    expect(parseScan(`]d2010890123456789417280731${"10"}B12`)).toEqual(all);
    // Serial, best before, an id we don't know and the price, before the batch.
    expect(parseScan(`010890123456789421SN9${GS}1528073124099${GS}17280731${"10"}B12`)).toEqual(all);
    expect(parseScan("(01)08901234567894(17)280700(10)B12")).toEqual(all);
  });

  it("reads a GS1 web address in a QR code", () => {
    expect(parseScan("https://id.gs1.org/01/08901234567894/10/B%2F12?17=280731&21=5")).toEqual({ codes: ["08901234567894", "8901234567894"], batchNo: "B/12", expiryMonth: "2028-07" });
    expect(parseScan("https://shop.example/01/08901234567894")?.codes[0]).toBe("08901234567894");
    expect(parseScan("https://shop.example/about")).toEqual({ codes: ["https://shop.example/about"] });
  });

  it("finds a 12 digit code that an iPhone reports with a 0 before it", () => {
    expect(parseScan("0036000291452")?.codes).toEqual(["0036000291452", "036000291452"]);
    expect(parseScan("8901234567890")?.codes).toEqual(["8901234567890"]);
  });

  it("always ends, also on a damaged code", () => {
    for (const broken of [`01089012345678941${GS}`, `0108901234567894${GS}${GS}`, `${GS}1`, "010890123456789417", " "]) expect(() => parseScan(broken)).not.toThrow();
  });

  it("counts once while a pack is in the picture", () => {
    const fresh = createScanGate(1000);
    expect([fresh("a", 0), fresh("a", 500), fresh("b", 600), fresh("a", 1600)]).toEqual([true, false, true, true]);
  });
});
