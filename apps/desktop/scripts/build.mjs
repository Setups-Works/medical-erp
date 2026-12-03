// Compiles main + preload with tsc and writes dist/nav.json from the web sidebar table (NAV-03: the desktop
// menu is built from the same generated navigation as the sidebar, never maintained by hand).
import { execFileSync } from "node:child_process";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const tsc = join(root, "node_modules", "typescript", "bin", "tsc");
execFileSync(process.execPath, [tsc, "-p", root], { stdio: "inherit" });

const src = readFileSync(join(root, "..", "web", "src", "config", "nav.generated.ts"), "utf8");
const items = src
  .split("\n")
  .map((l) => l.trim().replace(/,$/, ""))
  .filter((l) => l.startsWith('{"group"'))
  .map((l) => JSON.parse(l));
if (items.length === 0) throw new Error("No nav items found in nav.generated.ts (run pnpm gen:nav)");
mkdirSync(join(root, "dist"), { recursive: true });
writeFileSync(join(root, "dist", "nav.json"), JSON.stringify(items));
console.log(`desktop: built, ${items.length} nav items`);
