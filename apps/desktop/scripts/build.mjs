// Compiles main + preload with tsc. The menu bar (NAV-03) is built at run time from the signed-in person's menu.
import { execFileSync } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const tsc = join(root, "node_modules", "typescript", "bin", "tsc");
execFileSync(process.execPath, [tsc, "-p", root], { stdio: "inherit" });

console.log("desktop: built");
