import plan from "../../../../docs/mobile/screens.json";
import { customRoles, standardRoles } from "../../tests/support/roles";
import { accessTo, type Edition, entryOf, MENU, menuFor } from "./menu";

const may = (...lists: string[][]) => {
  const granted = new Set(lists.flat());
  return (p: string) => granted.has(p);
};
const labels = (edition: Edition, ...lists: string[][]) => {
  const { bar, more } = menuFor(may(...lists), edition);
  return { bar: bar.map((e) => e.label), more: more.map((e) => e.label) };
};

describe("the bottom bar between Home and More", () => {
  test.each<[string, Edition, string[], string[]]>([
    ["owner of a shop", "RETAIL", standardRoles.owner, ["Approvals", "Stock", "Reports"]],
    ["owner of a distributor", "WHOLESALE", standardRoles.owner, ["Approvals", "Stock", "Reports"]],
    ["branch manager", "RETAIL", standardRoles.branchManager, ["Approvals", "Stock", "Reports"]],
    ["person at the counter", "RETAIL", standardRoles.billingOperator, ["New bill", "Medicines", "Customers"]],
    ["pharmacist", "RETAIL", standardRoles.pharmacist, ["New bill", "Medicines", "Customers"]],
    ["distributor manager", "WHOLESALE", customRoles.distributorManager, ["Orders", "Dispatch", "Customers"]],
    ["salesman", "WHOLESALE", standardRoles.salesRep, ["Route", "Collect", "My day"]],
    ["delivery person", "WHOLESALE", customRoles.deliveryPerson, ["Deliveries"]],
    ["accountant", "RETAIL", standardRoles.accountant, ["Customers", "Money in and out", "Reports"]],
  ])("%s", (_who, edition, permissions, bar) => {
    expect(labels(edition, permissions).bar).toEqual(bar);
  });
});

test("the owner of a shop finds every counter screen under More, and nothing of a distributor", () => {
  const { more } = labels("RETAIL", standardRoles.owner);
  expect(more).toEqual(expect.arrayContaining(["New bill", "Medicines", "Customers", "New purchase", "Order from distributor", "Stock count", "Money in and out"]));
  for (const wholesale of ["Orders", "Dispatch", "Route", "Collect", "My day", "Deliveries"]) expect(more).not.toContain(wholesale);
});

test("a business that does both gets both", () => {
  expect(labels("BOTH", standardRoles.owner).more).toEqual(expect.arrayContaining(["New bill", "Orders", "Route"]));
});

test("a person with two jobs gets both, without doubles", () => {
  const { bar, more } = labels("BOTH", standardRoles.billingOperator, standardRoles.salesRep);
  expect(bar).toEqual(["New bill", "Route", "Collect"]);
  expect(more).toEqual(expect.arrayContaining(["My day", "Medicines", "Customers", "Bills"]));
  expect(new Set([...bar, ...more]).size).toBe(bar.length + more.length);
});

test("no permission means no entry", () => {
  expect(labels("BOTH")).toEqual({ bar: [], more: [] });
  // The standard cashier of a new business may not bill, so the app has nothing for them until the owner allows it.
  expect(labels("RETAIL", standardRoles.cashier)).toEqual({ bar: [], more: [] });
  expect(labels("RETAIL", standardRoles.cashier, ["sales.bill.create"]).bar).toEqual(["New bill"]);
});

describe("who may be on a path, from a push or a link too", () => {
  const salesman = may(standardRoles.salesRep);
  test.each([
    ["/home", "open"],
    ["/account", "open"],
    ["/route", "open"],
    ["/route/order", "open"],
    ["/orders", "denied"],
    ["/orders/invoice", "denied"],
    ["/routes", "unknown"],
    ["/something", "unknown"],
  ])("a salesman on %s: %s", (path, access) => expect(accessTo(path, salesman, "WHOLESALE")).toBe(access));

  test("the wrong edition is closed even with the permission", () => {
    expect(accessTo("/bill/new", may(standardRoles.owner), "WHOLESALE")).toBe("denied");
    expect(accessTo("/bill/new", may(standardRoles.owner), "RETAIL")).toBe("open");
  });
});

test("the menu agrees with the plan: route, edition and permissions", () => {
  for (const entry of MENU) {
    const screen = plan.screens.find((s) => s.key === entry.key)!;
    expect([entry.key, entry.route, entry.edition]).toEqual([screen.key, screen.route.replace("mobile:", ""), screen.edition]);
    for (const p of entry.permissions) expect(screen.permissions).toContain(p);
  }
  // Not in the menu: for everyone, or opened from another screen.
  const elsewhere = ["login", "home", "more", "alerts", "invoice", "order", "sync"];
  expect(plan.screens.map((s) => s.key).filter((k) => !elsewhere.includes(k)).sort()).toEqual(MENU.map((e) => e.key).sort());
});

test("the set-up is opened from Home, so it takes no place in the menu, and only the owner may be there", () => {
  const owner = [...standardRoles.owner, "tenancy.onboarding.manage"];
  expect(labels("RETAIL", owner)).toEqual(labels("RETAIL", standardRoles.owner));
  expect(accessTo("/setup", may(owner), "RETAIL")).toBe("open");
  expect(accessTo("/setup", may(standardRoles.pharmacist), "RETAIL")).toBe("denied");
});

test("a screen opened from another one belongs to its menu entry", () => {
  expect(entryOf("/orders/invoice")?.key).toBe("orders");
});
