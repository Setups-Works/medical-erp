#!/usr/bin/env node
/**
 * Claude Code PostToolUse hook (.claude/settings.json): after Claude edits UI source, run the design check (a second or so) and
 * hand any problem straight back so it is fixed in the same turn. Exit 2 = feedback to Claude; anything else is silent.
 */
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";

let file = "";
try {
  file = JSON.parse(readFileSync(0, "utf8"))?.tool_input?.file_path ?? "";
} catch {
  process.exit(0);
}
if (!/\/(apps\/web\/src|packages\/ui\/src)\/.+\.(tsx?|css)$/.test(file)) process.exit(0);

try {
  execFileSync("node", ["scripts/design/check-design.mjs"], { cwd: new URL("../..", import.meta.url).pathname, encoding: "utf8", stdio: "pipe" });
} catch (e) {
  process.stderr.write(`${e.stdout ?? ""}${e.stderr ?? ""}`);
  process.exit(2);
}
