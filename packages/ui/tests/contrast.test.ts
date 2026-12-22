import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * Colour contrast of the design tokens (PLT-42, WCAG 2.1 AA 1.4.3 and 1.4.11), checked on every build. Text must reach
 * 4.5 to 1 and the border of a form control 3 to 1, in Light and in Dark. Pairs that do not reach it yet are listed in
 * KNOWN_GAPS, which is also what the public accessibility statement admits to: a new failing pair fails this test, and
 * so does a listed pair that has since been fixed (so the list is never out of date).
 */
const css = readFileSync(join(__dirname, "../src/tokens/tokens.css"), "utf8");
const block = (selector: string) => css.slice(css.indexOf(selector)).match(/\{([^}]*)\}/)?.[1] ?? "";
const read = (body: string) => Object.fromEntries([...body.matchAll(/--([a-z0-9-]+):\s*(#[0-9a-f]{6,8})\b/gi)].map((m) => [m[1], m[2]]));

type Rgb = [number, number, number];
const rgb = (hex: string): Rgb => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)) as Rgb;
/** An 8-digit colour is laid over the surface under it, as the browser paints it. */
const over = (hex: string, surface: Rgb): Rgb => {
  const a = hex.length === 9 ? parseInt(hex.slice(7, 9), 16) / 255 : 1;
  return rgb(hex).map((c, i) => Math.round(c * a + (surface[i] ?? 0) * (1 - a))) as Rgb;
};
const lum = ([r, g, b]: Rgb) => {
  const lin = (v: number) => {
    const s = v / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
};
export const ratio = (a: Rgb, b: Rgb) => {
  const [x, y] = [lum(a), lum(b)];
  return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
};

const light = read(block(":root {"));
const dark = { ...light, ...read(block(":root.dark {")) };
const SURFACES = ["paper", "side", "raised", "sunken"] as const;
const TEXT = ["ink", "ink-2", "ink-3", "critical", "success", "data", "accent-color"] as const;

/** `scheme:text:surface`; fixing the colour means deleting its line here. */
const KNOWN_GAPS = new Set([
  "light:ink-3:sunken",
  "light:success:side",
  "light:success:sunken",
  "light:data:side",
  "light:data:sunken",
  "dark:critical:paper",
  "dark:critical:side",
  "dark:critical:raised",
  "dark:critical:sunken",
  "dark:success:paper",
  "dark:success:side",
  "dark:success:raised",
  "dark:success:sunken",
  "dark:data:paper",
  "dark:data:side",
  "dark:data:raised",
  "dark:data:sunken",
  "dark:ink-3:sunken",
]);

describe("design token contrast", () => {
  const found: string[] = [];
  for (const [scheme, tokens] of [["light", light], ["dark", dark]] as const) {
    for (const text of TEXT) {
      for (const surface of SURFACES) {
        const bg = rgb(tokens[surface]);
        if (ratio(over(tokens[text], bg), bg) < 4.5) found.push(`${scheme}:${text}:${surface}`);
      }
    }
  }

  it("the main text colours reach 4.5 to 1 on the page and card surfaces", () => {
    for (const scheme of ["light", "dark"]) {
      for (const text of ["ink", "ink-2"]) for (const s of SURFACES) expect(found, `${scheme} ${text} on ${s}`).not.toContain(`${scheme}:${text}:${s}`);
      for (const s of ["paper", "side", "raised"]) expect(found, `${scheme} ink-3 on ${s}`).not.toContain(`${scheme}:ink-3:${s}`);
    }
  });

  it("the border of a form control reaches 3 to 1 on the page", () => {
    for (const tokens of [light, dark]) {
      const bg = rgb(tokens.paper);
      expect(ratio(over(tokens["line-3"], bg), bg)).toBeGreaterThanOrEqual(3);
    }
  });

  it("every pair below 4.5 to 1 is listed as a known gap, and every listed gap is real", () => {
    expect(found.filter((p) => !KNOWN_GAPS.has(p)), "new pairs below 4.5 to 1").toEqual([]);
    expect([...KNOWN_GAPS].filter((p) => !found.includes(p)), "listed gaps that are now fine: remove them").toEqual([]);
  });

  it("reads the tokens it checks", () => {
    expect(light.paper).toBe("#ffffff");
    expect(dark.paper).toBe("#191919");
    expect(ratio(rgb("#000000"), rgb("#ffffff"))).toBeCloseTo(21, 0);
  });
});
