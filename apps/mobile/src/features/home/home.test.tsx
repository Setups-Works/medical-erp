import { act, fireEvent, screen, waitFor, within } from "@testing-library/react-native";
import { router } from "expo-router";
import { QueryClientProvider } from "@tanstack/react-query";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { dropCopiesOfOthers } from "@/offline/copies";
import { homeAnswers } from "../../../tests/support/home";
import { answer, json, keychain } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { customRoles, standardRoles } from "../../../tests/support/roles";
import { HomeScreen } from "./HomeScreen";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-router", () => ({ router: { navigate: jest.fn() } }));

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
type Answers = Record<string, unknown>;
const pathOf = (url: string) => url.replace(/^.*\/api\/v1/, "").replace(/\?.*$/, "");
const askedFor = (path: string) => server.mock.calls.map(([url]) => url).filter((url) => pathOf(url) === path).map((url) => new URL(url, "http://localhost").searchParams);
const BRANCHES = { items: [{ id: "b1", name: "Anna Nagar", code: "ANN", active: true }, { id: "b2", name: "Adyar", code: "ADY", active: true }] };

/** A number as an answer is a refusal with that status. */
function serve(permissions: readonly string[], edition: string, own: Answers = {}) {
  const answers: Answers = { ...homeAnswers(), "/auth/me": { permissions }, "/me/edition": { code: edition }, "/branches": { items: [] }, "/onboarding": { live: true }, ...own };
  server.mockImplementation(async (url) => {
    const found = answers[pathOf(url)];
    if (typeof found === "number") return json(found, { code: found === 403 ? "COMMON_PERMISSION_DENIED" : "COMMON_ERROR" });
    return json(200, typeof found === "function" ? found(new URL(url, "http://localhost").searchParams) : (found ?? { items: [] }));
  });
}
const noConnection = () => server.mockRejectedValue(new TypeError("Network request failed"));
const open = async () => {
  await renderScreen(
    <QueryClientProvider client={queryClient}>
      <HomeScreen />
    </QueryClientProvider>,
  );
};
const button = (name: string | RegExp) => screen.getByRole("button", { name });
const press = async (name: string | RegExp) => fireEvent.press(await screen.findByRole("button", { name }));
const goes = async (name: string | RegExp, path: string) => {
  await press(name);
  expect(router.navigate).toHaveBeenLastCalledWith(path);
};

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity, staleTime: 30_000 } });
  queryClient.clear();
  keychain.clear();
  jest.mocked(router.navigate).mockClear();
  await session.end();
  await dropCopiesOfOthers();
  server.mockReset();
  globalThis.fetch = server as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
});
afterEach(async () => {
  await act(async () => session.end());
});

describe("an owner", () => {
  test("sees the day's figures and what needs attention, and every card opens", async () => {
    serve(standardRoles.owner, "RETAIL");
    await open();
    await goes("Sales today, ₹84,260.00, +12.0% vs yesterday", "/reports");
    await goes("Collected: ₹61,840.00", "/money");
    await goes("Bills: 142", "/bills");
    await goes("To collect: ₹4,12,600.00", "/customers");
    await goes("To pay: ₹2,38,450.00", "/suppliers");
    await goes(/^3 approvals waiting/, "/approvals");
    expect(screen.getByText("Purchase, Discount")).toBeTruthy();
    await goes(/^18 batches near expiry/, "/stock");
    await goes(/^7 medicines low in stock/, "/distributors");
    await goes("New bill", "/bill/new");
    await goes("Alerts, 3 unread", "/alerts");
    expect(screen.getByLabelText(/^Sales in the last 7 days: .*₹84,260\.00$/)).toBeTruthy();
    // Nothing of a distributor, and nothing asked for it.
    expect(screen.queryByText("New orders")).toBeNull();
    for (const path of ["/sales-orders", "/dashboard/wholesale", "/field-sales/me", "/delivery-challans"]) expect(askedFor(path)).toHaveLength(0);
  });

  test("a figure the server leaves out is not shown, and no wrong 0 either", async () => {
    serve(standardRoles.branchManager, "RETAIL", { "/dashboard/home/overview": { kpis: [{ key: "SALES", value: "100.00", change: null }], days: [] } });
    await open();
    await screen.findByRole("button", { name: "Sales today, ₹100.00" });
    for (const label of ["Collected", "To collect", "To pay"]) expect(screen.queryByText(label)).toBeNull();
  });

  test("another branch gives that branch's figures", async () => {
    serve(standardRoles.owner, "RETAIL", { "/branches": BRANCHES });
    await session.setBranch("b1");
    await open();
    await press(/Anna Nagar\. Switch branch$/);
    await press(/^Adyar/);
    await screen.findByRole("button", { name: /Adyar\. Switch branch$/ });
    for (const path of ["/dashboard/home/overview", "/sales/invoices", "/stock/low-stock", "/stock/expiry", "/sales/held-bills"]) {
      await waitFor(() => expect(askedFor(path).map((q) => q.get("branchId"))).toEqual(expect.arrayContaining(["b1", "b2"])));
      expect(askedFor(path).at(-1)!.get("branchId")).toBe("b2");
    }
  });

  test("of a distributor also has the desk, and no route of their own", async () => {
    serve(standardRoles.owner, "WHOLESALE", { "/field-sales/me": { canSeeTeam: true } });
    await open();
    await goes("New orders: 6", "/orders");
    await goes(/^2 customers over the credit limit/, "/customers");
    expect(screen.getAllByText("To collect")).toHaveLength(1);
    expect(screen.queryByText(/isn't linked to a salesman/)).toBeNull();
    expect(screen.queryByRole("button", { name: "New bill" })).toBeNull();
  });
});

test("the counter: New bill first, today's bills, what to do and the last bills", async () => {
  serve(standardRoles.billingOperator, "RETAIL");
  await open();
  await goes("New bill", "/bill/new");
  await goes("Bills today: 38", "/bills");
  await goes("Sales today: ₹14,620.00", "/bills");
  await goes("Returns", "/returns/new");
  await goes(/^2 held bills/, "/bill/new");
  expect(await screen.findByText("INV/26-27/001205")).toBeTruthy();
  expect(screen.getByText(/^Walk-in · /)).toBeTruthy();
  // Not theirs: neither shown nor asked for.
  expect(screen.queryByRole("button", { name: "Order stock" })).toBeNull();
  for (const path of ["/dashboard/home/overview", "/approvals", "/stock/expiry"]) expect(askedFor(path)).toHaveLength(0);
});

test("the distributor's desk", async () => {
  serve(customRoles.distributorManager, "WHOLESALE");
  await open();
  await goes("To invoice: 4", "/orders");
  await goes("To dispatch: 9", "/dispatch");
  await goes("To collect: ₹4,12,600.00", "/customers");
  const order = button(/^Sample Medicals/);
  expect(within(order).getByText("₹2,250.00")).toBeTruthy();
  expect(within(order).getByText(/^Salesman visit · /)).toBeTruthy();
  await goes("See all orders", "/orders");
});

describe("a salesman", () => {
  test("sees today's shops, orders and own collections", async () => {
    serve(standardRoles.salesRep, "WHOLESALE");
    await open();
    await goes("Continue route", "/route");
    expect(screen.getByText("1 of 3 shops visited")).toBeTruthy();
    expect(screen.getByText("Next: Test Medical Hall")).toBeTruthy();
    expect(screen.getByText(/ · Sample beat$/)).toBeTruthy();
    await goes("Orders today: ₹18,640.00, 3 orders, before GST", "/my-day");
    await goes("Collected: ₹32,500.00", "/collect");
    // Targets need a permission of their own.
    expect(askedFor("/sales-targets")).toHaveLength(0);
  });

  test("with the permission also sees the target", async () => {
    serve([...standardRoles.salesRep, "sales.target.view"], "WHOLESALE");
    await open();
    expect(await screen.findByText("₹42,000.00 of ₹6,00,000.00")).toBeTruthy();
    expect(screen.getByText("7%")).toBeTruthy();
    expect(askedFor("/sales-targets")[0]!.get("salesmanId")).toBe("s1");
  });

  test("who may manage all payments is not shown everybody's as their own", async () => {
    serve([...standardRoles.salesRep, "payment.customer.manage"], "WHOLESALE");
    await open();
    await screen.findByText("1 of 3 shops visited");
    expect(screen.queryByText("Collected")).toBeNull();
  });

  test("whose login is not linked is told whom to ask", async () => {
    serve(standardRoles.salesRep, "WHOLESALE", { "/field-sales/me": {} });
    await open();
    expect(await screen.findByText(/isn't linked to a salesman yet/)).toBeTruthy();
    expect(askedFor("/field-sales/day")).toHaveLength(0);
  });
});

describe("a delivery person", () => {
  test("sees what is left, the one waiting longest first", async () => {
    serve(customRoles.deliveryPerson, "WHOLESALE");
    await open();
    await goes("Next: Sample Medicals", "/deliveries");
    expect(screen.getByText("2 of 5 delivered")).toBeTruthy();
    expect(screen.getByText("3 left")).toBeTruthy();
    expect(screen.getByLabelText("Boxes left: 6")).toBeTruthy();
    expect(screen.getByText("3 boxes · DC/26-27/000011")).toBeTruthy();
  });

  test("boxes are not counted from a part of them", async () => {
    serve(customRoles.deliveryPerson, "WHOLESALE", { "/delivery-challans": (q: URLSearchParams) => ({ items: q.get("status") === "DISPATCHED" ? [{ id: "1", customerName: "Sample Medicals", parcels: 3 }] : [], totalItems: q.get("status") === "DISPATCHED" ? 240 : 0 }) });
    await open();
    await screen.findByLabelText("Deliveries left: 240");
    expect(screen.queryByText("Boxes left")).toBeNull();
  });

  test("with nothing to deliver is told so", async () => {
    serve(customRoles.deliveryPerson, "WHOLESALE", { "/delivery-challans": { items: [], totalItems: 0 } });
    await open();
    expect(await screen.findByText("Nothing to deliver now.")).toBeTruthy();
  });
});

test("somebody without any figures gets their part of the menu", async () => {
  serve(standardRoles.accountant, "RETAIL");
  await open();
  expect(await screen.findByText("Money in and out")).toBeTruthy();
});

test("without a connection the last figures stay, with their time, and no bill that can name a patient", async () => {
  serve(standardRoles.billingOperator, "RETAIL");
  await open();
  await screen.findByLabelText("Bills today: 38");
  await screen.findByText("INV/26-27/001205");
  await screen.unmount();
  queryClient.clear();
  noConnection();
  await open();
  expect(await screen.findByLabelText("Bills today: 38")).toBeTruthy();
  expect(await screen.findByText(/^No connection\. This was saved /)).toBeTruthy();
  expect(screen.getByText("2 held bills")).toBeTruthy();
  expect(screen.queryByText("INV/26-27/001205")).toBeNull();
  expect(screen.queryByText("Couldn’t load the figures.")).toBeNull();
});

test("one figure that fails does not hide the others, and can be tried again", async () => {
  serve(standardRoles.owner, "RETAIL", { "/dashboard/home/overview": 500 });
  await open();
  await screen.findByRole("button", { name: "Try again" });
  expect(await screen.findByText(/^18 batches near expiry/)).toBeTruthy();
  serve(standardRoles.owner, "RETAIL");
  await press("Try again");
  expect(await screen.findByRole("button", { name: /^Sales today, ₹84,260\.00/ })).toBeTruthy();
  await waitFor(() => expect(screen.queryByRole("button", { name: "Try again" })).toBeNull());
});

test("a permission taken away since takes its card away, without an error", async () => {
  serve(standardRoles.owner, "RETAIL", { "/approvals": 403 });
  await open();
  await screen.findByText(/^18 batches near expiry/);
  expect(screen.queryByText(/approvals? waiting/)).toBeNull();
  expect(screen.queryByRole("button", { name: "Try again" })).toBeNull();
});
