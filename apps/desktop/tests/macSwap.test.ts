import { chmodSync, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { bundleOf, canReplace, clearStages, swapIn } from "../src/updater/macSwap";

const dirs: string[] = [];
afterEach(() => dirs.splice(0).forEach((d) => rmSync(d, { recursive: true, force: true })));

function installed() {
  const root = mkdtempSync(join(tmpdir(), "meno-swap-"));
  dirs.push(root);
  const app = (path: string, version: string) => {
    mkdirSync(path, { recursive: true });
    writeFileSync(join(path, "version"), version);
    return path;
  };
  return { root, bundle: app(join(root, "My shop.app"), "1"), next: app(join(root, ".meno-update-x", "Marunthagam.app"), "2") };
}
const version = (bundle: string) => readFileSync(join(bundle, "version"), "utf8");

describe("a Mac app that replaces itself", () => {
  it("knows its own folder", () => {
    expect(bundleOf("/Applications/Marunthagam.app/Contents/MacOS/Marunthagam")).toBe("/Applications/Marunthagam.app");
  });

  it("puts the new version in the old one's place, under the name it had, and tidies up at the next start", () => {
    const { root, bundle, next } = installed();
    expect(swapIn(next, bundle)).toBe(true);
    expect(version(bundle)).toBe("2");
    clearStages(bundle);
    expect(readdirSync(root)).toEqual(["My shop.app"]);
  });

  it("puts the old version back when the new one can't take its place", () => {
    const { bundle, next } = installed();
    rmSync(next, { recursive: true });
    expect(swapIn(next, bundle)).toBe(false);
    expect(version(bundle)).toBe("1");
  });

  it("removes nothing while the app itself is missing", () => {
    const { root, bundle } = installed();
    rmSync(bundle, { recursive: true });
    clearStages(bundle);
    expect(existsSync(join(root, ".meno-update-x"))).toBe(true);
  });

  it("doesn't try in a folder it may not write to", () => {
    const { root, bundle } = installed();
    expect(canReplace(bundle)).toBe(true);
    chmodSync(root, 0o555);
    // Windows has no such folder permission, and never runs this updater.
    expect(canReplace(bundle)).toBe(process.platform === "win32");
    chmodSync(root, 0o755);
  });
});
