import { describe, expect, it, vi } from "vitest";

vi.mock("electron", () => ({ ipcMain: { handle: vi.fn() } }));
const { sanitizePrint } = await import("../src/devices/printer/silentPrint");

const PRINTERS = ["Counter Thermal", "Office A4"];

describe("sanitizePrint", () => {
  it("prints on the default printer when none is named", () => {
    expect(sanitizePrint(undefined, PRINTERS)).toEqual({ silent: true, printBackground: true, copies: 1 });
    expect(sanitizePrint({ deviceName: "" }, PRINTERS)?.deviceName).toBeUndefined();
  });
  it("accepts only printers the system lists", () => {
    expect(sanitizePrint({ deviceName: "Counter Thermal" }, PRINTERS)?.deviceName).toBe("Counter Thermal");
    expect(sanitizePrint({ deviceName: "\\\\evil\\share" }, PRINTERS)).toBeNull();
    expect(sanitizePrint({ deviceName: 42 }, PRINTERS)).toBeNull();
  });
  it("keeps copies between 1 and 5 and whole", () => {
    expect(sanitizePrint({ copies: 0 }, PRINTERS)?.copies).toBe(1);
    expect(sanitizePrint({ copies: 3 }, PRINTERS)?.copies).toBe(3);
    expect(sanitizePrint({ copies: 99 }, PRINTERS)?.copies).toBe(5);
    expect(sanitizePrint({ copies: 1.5 }, PRINTERS)?.copies).toBe(1);
    expect(sanitizePrint({ copies: "2" }, PRINTERS)?.copies).toBe(1);
  });
});
