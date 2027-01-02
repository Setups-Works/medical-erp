/* global test, expect, __dirname */
// JavaScript, because the app's TypeScript has no Node types.
const { execFileSync } = require("node:child_process");
const path = require("node:path");

test("the colours match packages/ui/src/tokens", () => {
  const script = path.resolve(__dirname, "../../../scripts/mobile/build-tokens.mjs");
  expect(execFileSync(process.execPath, [script, "--check"], { encoding: "utf8" })).toContain("match");
});
