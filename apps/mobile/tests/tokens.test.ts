import { dark, light } from "@/theme/tokens";

test("mixed colours are worked out as the browser does", () => {
  expect(light.accents.green).toEqual({ color: "#0b6e5f", wash: "#0b6e5f14", line: "#0b6e5f4d" });
  expect(light.tints.blue.background).toBe("#e6ebef");
  expect(dark.accents.ink?.color).toBe(dark.colours.ink);
});

const luminance = (hex: string) => {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((c) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)) as [number, number, number];
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a: string, b: string) => {
  const [x, y] = [luminance(a), luminance(b)].sort((p, q) => q - p) as [number, number];
  return (x + 0.05) / (y + 0.05);
};

test.each([["light", light], ["dark", dark]] as const)("%s: text can be read", (_, s) => {
  for (const c of ["ink", "ink2", "ink3", "critical", "success"] as const) expect(contrast(s.colours[c], s.colours.raised)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(s.colours.paper, s.accents.green.color)).toBeGreaterThanOrEqual(4.5);
});
