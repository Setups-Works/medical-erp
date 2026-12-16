import { describe, expect, it } from "vitest";
import { barcodeSymbol, code128Values, encodeCode128, encodeEan13, isEan13 } from "../src/barcode";

// Reads the modules back into digits with the standard tables: a check that the encoder and the tables agree.
const L = ["0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011"];

describe("EAN-13", () => {
  it("accepts only 13 digits with a right check digit", () => {
    expect(isEan13("4006381333931")).toBe(true);
    expect(isEan13("5901234123457")).toBe(true);
    expect(isEan13("4006381333932")).toBe(false);
    expect(isEan13("400638133393")).toBe(false);
    expect(isEan13("40063813339311")).toBe(false);
    expect(isEan13("40063813339A1")).toBe(false);
  });

  it("draws 95 modules with start, centre and end guards", () => {
    const m = encodeEan13("4006381333931");
    expect(m).toHaveLength(95);
    expect(m.slice(0, 3)).toBe("101");
    expect(m.slice(45, 50)).toBe("01010");
    expect(m.slice(92)).toBe("101");
  });

  it("encodes the known symbol of 5901234123457 (first digit 5 → LGGLLG, right side R)", () => {
    expect(encodeEan13("5901234123457")).toBe(
      "101" + "0001011" + "0100111" + "0110011" + "0010011" + "0111101" + "0011101" + "01010" + "1100110" + "1101100" + "1000010" + "1011100" + "1001110" + "1000100" + "101",
    );
  });

  it("uses the left L set when every digit has L parity (first digit 0)", () => {
    const m = encodeEan13("0000000000000");
    expect(m.slice(3, 45)).toBe(L[0]!.repeat(6));
  });

  it("refuses a code that is not a valid EAN-13", () => {
    expect(() => encodeEan13("4006381333932")).toThrow();
  });
});

describe("Code 128 set B", () => {
  it("computes the check value (weights 1, 2, 3 … from the start code, modulo 103)", () => {
    // Values of "PJJ123C" are the same in sets A and B; with start B 104 the sum is 879 and 879 mod 103 = 55.
    const v = code128Values("PJJ123C");
    expect(v[0]).toBe(104);
    expect(v.slice(1, -1)).toEqual([48, 42, 42, 17, 18, 19, 35]);
    expect(v.at(-1)).toBe(55);
  });

  it("starts with the start-B pattern, ends with the stop pattern and is a whole number of 11-module symbols", () => {
    const m = encodeCode128("Ab-1");
    expect(m.startsWith("11010010000")).toBe(true);
    expect(m.endsWith("1100011101011")).toBe(true);
    // start + 4 data + check = 6 symbols of 11 modules, stop 13.
    expect(m).toHaveLength(6 * 11 + 13);
  });

  it("encodes a single space as value 0", () => {
    expect(code128Values(" ")).toEqual([104, 0, 104 % 103]);
  });

  it("refuses characters outside printable ASCII", () => {
    expect(() => encodeCode128("café")).toThrow();
  });
});

describe("barcodeSymbol", () => {
  it("uses EAN-13 for a valid 13-digit code and Code 128 for everything else", () => {
    expect(barcodeSymbol("4006381333931")?.kind).toBe("EAN13");
    expect(barcodeSymbol("4006381333932")?.kind).toBe("CODE128");
    expect(barcodeSymbol("SUP-77")?.kind).toBe("CODE128");
    expect(barcodeSymbol("96385074")?.kind).toBe("CODE128");
  });

  it("returns null for an empty or undrawable code", () => {
    expect(barcodeSymbol("")).toBeNull();
    expect(barcodeSymbol("café")).toBeNull();
  });
});
