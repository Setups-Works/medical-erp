import type { Checklist } from "@marunthagam/api-client";
import { firstPage, fixOf, nextPage, PAGES, STEPS, stepDone } from "./steps";

const ALL = ["BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION", "TEAM", "DATA", "DEVICES"];
const list = (...done: string[]): Checklist => ({ steps: ALL.map((code) => ({ code, available: true, status: done.includes(code) ? "DONE" : "TODO" })) });

test("every page is in exactly one of the six steps, in order", () => {
  expect(STEPS.flatMap((s) => [...s.pages])).toEqual([...PAGES]);
  expect(STEPS).toHaveLength(6);
});

test("a new shop starts with the account, another one where it stopped", () => {
  expect(firstPage(list())).toBe("ACCOUNT");
  expect(firstPage(list("BUSINESS"))).toBe("COMPANY");
  expect(firstPage(list("BUSINESS", "COMPANY", "LICENCES", "BRANCHES"))).toBe("BOOKS");
  // Team and devices are not on the phone, so they hold nothing up.
  expect(firstPage(list("BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION", "DATA"))).toBe("GO_LIVE");
});

test("after saving comes what is not done: later pages first, then one left behind", () => {
  expect(nextPage("ACCOUNT", list())).toBe("BUSINESS");
  expect(nextPage("COMPANY", list("BUSINESS", "COMPANY", "LICENCES"))).toBe("BRANCHES");
  expect(nextPage("DATA", list("BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "CONFIGURATION", "DATA"))).toBe("BOOKS");
});

test("a step the server does not offer yet, or that was skipped, is passed by", () => {
  const steps = list("BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION").steps!;
  expect(firstPage({ steps: steps.map((s) => (s.code === "DATA" ? { ...s, available: false } : s)) })).toBe("GO_LIVE");
  expect(firstPage({ steps: steps.map((s) => (s.code === "DATA" ? { ...s, status: "SKIPPED" } : s)) })).toBe("GO_LIVE");
});

test("a step is done when all its pages are", () => {
  expect(stepDone(1, list("BUSINESS"))).toBe(false);
  expect(stepDone(1, list("BUSINESS", "COMPANY"))).toBe(true);
  expect(stepDone(5, list(...ALL))).toBe(false);
});

test("every check of the server leads to the page that puts it right", () => {
  expect(["STEP_COMPANY", "LICENCES_VALID", "INVOICE_SERIES", "OWNER_EMAIL_VERIFIED", "SOMETHING_NEW"].map(fixOf)).toEqual(["COMPANY", "LICENCES", "BOOKS", "ACCOUNT", undefined]);
});
