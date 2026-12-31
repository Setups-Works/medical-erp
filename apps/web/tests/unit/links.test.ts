import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, relative } from "node:path";
import { describe, expect, it } from "vitest";

/**
 * The static site serves /page/ (next.config.ts trailingSlash). A link written as /page asks for a file that isn't there, so the
 * browser reloads the whole app and unsaved work on the page is lost. Every inside link therefore ends its path with a slash.
 */
const SRC = join(__dirname, "../../src");
const LINK = /(?:href=\{?|href:\s*|push\(|replace\()["`](\/[a-z0-9/-]*[a-z0-9])(?=["`?#])/g;

const files = (dir: string): string[] =>
  readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return name === "mocks" ? [] : files(path);
    return /\.tsx?$/.test(name) && !/\.test\./.test(name) ? [path] : [];
  });

describe("inside links", () => {
  it("end with a slash, so a click doesn't reload the whole app", () => {
    const wrong = files(SRC).flatMap((f) => [...readFileSync(f, "utf8").matchAll(LINK)].map((m) => `${relative(SRC, f)}: ${m[1]}`));
    expect(wrong).toEqual([]);
  });
});
