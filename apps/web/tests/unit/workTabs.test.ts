import { describe, expect, it } from "vitest";
import { NO_TABS, TAB_KINDS, kindOf, openTabs, reduceTabs, tabHref, tabTitle, type TabAction, type TabState } from "@/features/workTabs/model";

const run = (...actions: TabAction[]): TabState => actions.reduce(reduceTabs, NO_TABS);
const visit = (id: string, href: string, back = false): TabAction => ({ type: "visit", id, href, content: null, back });
const add = (id: string, href: string): TabAction => ({ type: "add", id, href, content: null });
const typed = (id: string, name?: string): TabAction => ({ type: "report", id, report: { dirty: true, name } });
const titles = (s: TabState) => openTabs(s).map(tabTitle);

const POS = "/sales/pos/";
const ORDER = "/sales/orders/new/";

describe("work tabs", () => {
  it("writes an address one way", () => {
    expect(tabHref("/sales/pos")).toBe(POS);
    expect(tabHref("/sales/pos/?recall=1#x")).toBe("/sales/pos/?recall=1");
    expect(kindOf("/sales/pos?recall=1")?.label).toBe("Bill");
    expect(kindOf("/sales/invoices/")).toBeUndefined();
    expect(TAB_KINDS.every((k) => k.path === tabHref(k.path) && k.home === tabHref(k.home))).toBe(true);
  });

  it("numbers tabs of a kind and reuses a number that is free again", () => {
    const s = run(visit("a", POS), add("b", POS), add("c", POS), { type: "close", id: "b" }, add("d", POS));
    expect(titles(s)).toEqual(["Bill 1", "Bill 3", "Bill 2"]);
    expect(s.activeId).toBe("d");
  });

  it("goes back to the half-typed bill, but starts a new order beside a half-typed one", () => {
    expect(titles(run(visit("a", POS), typed("a", "Ravi"), visit("b", POS)))).toEqual(["Bill 1 · Ravi"]);
    expect(titles(run(visit("a", ORDER), typed("a"), visit("b", ORDER)))).toEqual(["Sales order 1", "Sales order 2"]);
    expect(titles(run(visit("a", ORDER), typed("a"), visit("b", ORDER, true)))).toEqual(["Sales order 1"]);
  });

  it("starts an empty tab afresh on another address and leaves a typed one alone", () => {
    const fresh = run(visit("a", POS), visit("b", "/sales/pos/?recall=1"));
    expect(fresh.tabs).toMatchObject([{ id: "a", href: "/sales/pos/?recall=1", rev: 1 }]);
    const beside = run(visit("a", POS), typed("a"), visit("b", "/sales/pos/?recall=1"));
    expect(beside.tabs.map((t) => t.id)).toEqual(["a", "b"]);
  });

  it("keeps typed tabs on other pages and drops empty and finished ones", () => {
    const s = run(visit("a", POS), typed("a"), visit("b", ORDER), typed("b"), { type: "finish", id: "b" }, add("c", POS), { type: "settle", left: true });
    expect(s.tabs.map((t) => t.id)).toEqual(["a"]);
    expect(s.activeId).toBeNull();
  });
});
