import { describe, expect, it } from "vitest";
import { moduleDots, packBits, qrModules } from "@/features/catalog/labelRaster";

describe("label in printer dots (INV-15)", () => {
  it("gives every bar the same whole width, and refuses one too thin to scan", () => {
    expect(moduleDots(95, 10, 304)).toBe(2);
    expect(moduleDots(95, 10, 600)).toBe(5);
    expect(moduleDots(200, 10, 304)).toBeNull();
  });

  it("packs dots eight to a byte, first dot highest, rows padded", () => {
    const w = 10;
    const rgba = new Uint8ClampedArray(w * 2 * 4).fill(255);
    for (const at of [0, 9, w + 7]) rgba.set([0, 0, 0], at * 4);
    expect([...packBits(rgba, w, 2)]).toEqual([0x80, 0x40, 0x01, 0]);
  });

  it("draws a QR with its three corner squares", () => {
    const qr = qrModules("8901234567890");
    expect(qr.length).toBe(21);
    for (const [y, x] of [[0, 0], [0, 14], [14, 0]] as const) expect(qr[y]!.slice(x, x + 7).every(Boolean)).toBe(true);
    expect(qr[14]!.slice(14).every(Boolean)).toBe(false);
  });
});
