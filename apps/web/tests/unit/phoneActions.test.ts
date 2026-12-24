import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/** Below 768 px a DataList shows `stacked`, not its columns. A list whose buttons sit in an "act" column must repeat them there. */
const SRC = join(__dirname, "../../src/features");
const files = (dir: string): string[] =>
  readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? files(path) : name.endsWith(".tsx") ? [path] : [];
  });

describe("lists on a phone", () => {
  it("keep the row buttons", () => {
    const lost = files(SRC).filter((f) => {
      const code = readFileSync(f, "utf8");
      return /id: "act"/.test(code) && /stacked=\{/.test(code) && !/c\.id === "act"/.test(code);
    });
    expect(lost).toEqual([]);
  });
});
