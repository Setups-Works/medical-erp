import { entryOf } from "./menu";
import { screenFor, WEB_LINKS } from "./webLinks";

const all = () => true;

test("every line points to a screen of the menu", () => {
  for (const [, app] of WEB_LINKS) expect([app, entryOf(app)?.route]).toEqual([app, app]);
});

test("finds the app's screen for a web address", () => {
  expect(screenFor("/admin/approvals/?type=discount", all, "BOTH")).toBe("/approvals");
  expect(screenFor("/inventory/low-stock", all, "BOTH")).toBe("/stock");
  expect(screenFor("/inventory/audit", all, "BOTH")).toBe("/stock-count");
  expect(screenFor("/masters/customers/detail?id=1", all, "BOTH")).toBe("/customers");
});

test("goes Home for the rest", () => {
  for (const link of ["", "/admin/license", "/inventoryx", "https://other.example/admin/approvals", "//other.example"]) expect(screenFor(link, all, "BOTH")).toBe("/home");
  expect(screenFor("/admin/approvals", () => false, "BOTH")).toBe("/home");
  expect(screenFor("/sales/orders", all, "RETAIL")).toBe("/home");
});
