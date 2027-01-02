/* global __dirname, expect, test */
// JavaScript because it reads the folder: the app itself has no Node types.
import { existsSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { MENU, SCREENS } from "./menu";

const app = join(__dirname, "../../app/(app)");

test("`built` says whether the screen's file exists", () => {
  for (const e of MENU) expect([e.key, [".tsx", "/index.tsx"].some((end) => existsSync(app + e.route + end))]).toEqual([e.key, e.built]);
});

test("every screen file is declared, or the router shows an empty page", () => {
  const files = readdirSync(app, { recursive: true }).filter((f) => f.endsWith(".tsx") && !f.endsWith("_layout.tsx"));
  expect(files.map((f) => f.replace(/\.tsx$/, "")).sort()).toEqual([...SCREENS].sort());
});

test("a built screen has its flow, so its main path is tried in the whole app", () => {
  const flows = readdirSync(join(__dirname, "../../tests/flows"));
  expect(MENU.filter((e) => e.built && !flows.includes(`${e.key}.yaml`)).map((e) => e.key)).toEqual([]);
});
