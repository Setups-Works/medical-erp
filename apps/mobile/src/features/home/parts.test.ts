import type { Edition } from "@/access/menu";
import { customRoles, standardRoles } from "../../../tests/support/roles";
import { homeParts } from "./parts";

const shown = (edition: Edition, permissions: readonly string[]) =>
  Object.entries(homeParts((p) => permissions.includes(p), edition))
    .filter(([, yes]) => yes)
    .map(([part]) => part);

test.each<[string, Edition, readonly string[], string[]]>([
  ["owner of a shop", "RETAIL", standardRoles.owner, ["owner", "bills", "approvals", "held", "expiry", "lowStock"]],
  ["owner of a distributor", "WHOLESALE", standardRoles.owner, ["owner", "bills", "desk", "toDispatch", "credit", "route", "approvals", "expiry", "lowStock"]],
  ["person at the counter", "RETAIL", standardRoles.billingOperator, ["counter", "lastBills", "held"]],
  ["pharmacist", "RETAIL", standardRoles.pharmacist, ["counter", "lastBills", "held", "expiry", "lowStock"]],
  ["distributor manager", "WHOLESALE", customRoles.distributorManager, ["desk", "toDispatch", "credit", "expiry"]],
  ["salesman", "WHOLESALE", standardRoles.salesRep, ["route"]],
  ["delivery person", "WHOLESALE", customRoles.deliveryPerson, ["deliveries"]],
  ["accountant", "RETAIL", standardRoles.accountant, []],
  ["cashier with nothing", "BOTH", standardRoles.cashier, []],
])("%s", (_who, edition, permissions, parts) => expect(shown(edition, permissions)).toEqual(parts));

test("two jobs give the cards of both", () => {
  expect(shown("BOTH", [...standardRoles.billingOperator, ...standardRoles.salesRep])).toEqual(["counter", "lastBills", "route", "held"]);
});

test("the edition closes a part even with the permission", () => {
  expect(shown("WHOLESALE", standardRoles.billingOperator)).toEqual([]);
  expect(shown("RETAIL", customRoles.deliveryPerson)).toEqual([]);
});
