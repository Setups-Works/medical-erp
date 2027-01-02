import { todosFor } from "./todo";

const words = (...args: Parameters<typeof todosFor>) => todosFor(...args).map((t) => [t.title, t.sub, t.path]);

test("one and many, most urgent first", () => {
  expect(words({ approvals: { count: 1 }, overLimit: 2, held: { count: 1 }, expiry: { count: 18, note: "90" }, lowStock: { count: 1 } }, true)).toEqual([
    ["1 approval waiting", "Somebody asked for your decision", "/approvals"],
    ["2 customers over the credit limit", "Check before you send more goods", "/customers"],
    ["1 held bill", "Finish it or discard it", "/bill/new"],
    ["18 batches near expiry", "Within 90 days", "/stock"],
    ["1 medicine low in stock", "Order from your distributor", "/distributors"],
  ]);
});

test("who can't order is led to the stock", () => {
  expect(words({ approvals: { count: 2, note: "Purchase, Discount" }, lowStock: { count: 7 } }, false)).toEqual([
    ["2 approvals waiting", "Purchase, Discount", "/approvals"],
    ["7 medicines low in stock", "At or below the reorder level", "/stock"],
  ]);
});

test("nothing to do is no row", () => expect(words({ approvals: { count: 0 }, overLimit: 0, held: { count: 0 }, expiry: undefined }, true)).toEqual([]));
