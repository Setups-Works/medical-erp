import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { formatLicenseKey, groupLicenseKeyInput, LICENSE_KEY_ALPHABET, licenseKeyForm, licenseKeyLast4, licenseKeyMessage, parseLicenseKey } from "../src/licenseKey";

type Vector = { name: string; input: string; expected: { ok: true; canonical: string; display: string } | { ok: false; problem: string } };
const file = JSON.parse(readFileSync(path.resolve(__dirname, "../../../contracts/licensing/license-key-vectors.json"), "utf8")) as { alphabet: string; cases: Vector[] };

describe("license key: the shared vectors (contracts/licensing)", () => {
  it("uses the same alphabet as the server", () => {
    expect(LICENSE_KEY_ALPHABET).toBe(file.alphabet);
  });

  for (const c of file.cases) {
    it(c.name, () => {
      const r = parseLicenseKey(c.input);
      if (c.expected.ok) {
        expect(r).toEqual({ ok: true, canonical: c.expected.canonical, display: c.expected.display });
        expect(formatLicenseKey(c.expected.canonical)).toBe(c.expected.display);
      } else {
        expect(r).toEqual({ ok: false, problem: c.expected.problem });
      }
    });
  }
});

describe("license key: typing", () => {
  const key = file.cases.find((c) => c.expected.ok)!;
  const display = (key.expected as { display: string }).display;

  it("groups as it is typed and keeps at most one key", () => {
    expect(groupLicenseKeyInput("")).toBe("");
    expect(groupLicenseKeyInput("me")).toBe("ME");
    expect(groupLicenseKeyInput("men0")).toBe("MENO");
    expect(groupLicenseKeyInput("meno5ns3")).toBe("MENO-5NS3");
    expect(groupLicenseKeyInput("MENO-5NS3J-RB")).toBe("MENO-5NS3J-RB");
    expect(groupLicenseKeyInput(display.toLowerCase().replaceAll("-", " ") + " extra characters")).toBe(display.slice(0, 5) + display.slice(5).replace(/-/g, "").slice(0, 20).replace(/(.{5})(?=.)/g, "$1-"));
  });

  it("adds Marunthagam when only the 20 characters are pasted, and reads look-alikes", () => {
    expect(groupLicenseKeyInput(display.slice(5))).toBe(display);
    expect(groupLicenseKeyInput("MENO-OILLO")).toBe("MENO-01110");
  });

  it("a pasted valid key validates and the form trims it", () => {
    expect(licenseKeyForm.safeParse({ licenseKey: `  ${display}  ` }).success).toBe(true);
    expect(licenseKeyMessage(display)).toBeUndefined();
  });

  it("says what is wrong in plain words", () => {
    expect(licenseKeyMessage("MENO-12345")).toMatch(/doesn't look like a Marunthagam license key/);
    const wrongCheck = display.slice(0, -1) + (display.endsWith("0") ? "1" : "0");
    expect(licenseKeyMessage(wrongCheck)).toMatch(/typing mistake/);
    expect(licenseKeyForm.safeParse({ licenseKey: "" }).success).toBe(false);
  });

  it("shows only the last four", () => {
    expect(licenseKeyLast4(display)).toBe(display.slice(-4));
  });
});
