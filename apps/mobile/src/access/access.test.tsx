import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { renderRouter } from "expo-router/testing-library";
import { queryClient } from "@/api/queryClient";
import { ALL_BRANCHES, session } from "@/api/session";
import { dropCopiesOfOthers } from "@/offline/copies";
import { outbox } from "@/offline/outbox";
import { answer, json, keychain } from "../../tests/support/phone";
import { customRoles, standardRoles } from "../../tests/support/roles";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());
jest.mock("expo-local-authentication", () => ({ hasHardwareAsync: jest.fn(async () => false), isEnrolledAsync: jest.fn(async () => false), authenticateAsync: jest.fn() }));
jest.mock("@/theme/fonts", () => ({ ...jest.requireActual("@/theme/fonts"), fontFiles: {} }));

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
const asked = (path: string) => server.mock.calls.filter(([url]) => url.includes(path)).length;
const branch = (id: string, name: string, active = true) => ({ id, name, code: name.slice(0, 3).toUpperCase(), city: "Chennai", active, headOffice: id === "b1" });

function serve(permissions: string[], edition = "RETAIL", branches: object[] = [branch("b1", "Anna Nagar")]) {
  server.mockImplementation(async (url) => {
    if (url.includes("/auth/me")) return json(200, { permissions });
    if (url.includes("/me/edition")) return json(200, { code: edition });
    if (url.includes("/branches")) return json(200, { items: branches });
    if (url.includes("/app/refresh")) return json(200, answer(2));
    return json(204);
  });
}
/** The real routes of the app, opened at a path as a link or a push would. */
const openAt = (initialUrl: string) => renderRouter("./app", { initialUrl });
const bar = () => screen.getAllByRole("tab").map((t) => t.props.accessibilityLabel as string);
const tab = (name: string) => fireEvent.press(screen.getByRole("tab", { name }));

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity, staleTime: 30_000 } });
  keychain.clear();
  await session.end();
  await dropCopiesOfOthers();
  server.mockReset();
  globalThis.fetch = server as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
});
afterEach(async () => {
  await act(async () => session.end());
});

test("the bar and Home follow the person's permissions", async () => {
  serve(customRoles.deliveryPerson, "WHOLESALE");
  await openAt("/");
  await screen.findByText(/^Good (morning|afternoon|evening), Test$/);
  await waitFor(() => expect(bar()).toEqual(["Home", "Deliveries", "More"]));
  await tab("More");
  expect(await screen.findByText("My account")).toBeTruthy();
});

test("a link to a screen without permission shows why, with a way back", async () => {
  serve(standardRoles.salesRep, "WHOLESALE");
  await openAt("/orders/invoice");
  expect(await screen.findByText(/You don't have permission to open this/)).toBeTruthy();
  await fireEvent.press(screen.getByRole("button", { name: "Go to Home" }));
  expect(await screen.findByText(/^Good /)).toBeTruthy();
});

test("a path that doesn't exist says so, and a screen still to come says where to go", async () => {
  serve(standardRoles.owner);
  await openAt("/nothing/here");
  expect(await screen.findByText("This page isn't in the app.")).toBeTruthy();
  await tab("Stock");
  expect(await screen.findByText(/not in the app yet/)).toBeTruthy();
});

test("no answer from the server is not the same as no permission", async () => {
  server.mockRejectedValue(new TypeError("Network request failed"));
  await openAt("/");
  expect(await screen.findByText(/Check the internet connection/)).toBeTruthy();
  serve(standardRoles.billingOperator);
  await fireEvent.press(screen.getByRole("button", { name: "Try again" }));
  await waitFor(() => expect(bar()).toEqual(["Home", "New bill", "Medicines", "Customers", "More"]));
});

test("signing in as another person clears the first one's data and menu", async () => {
  serve(standardRoles.owner);
  await openAt("/");
  await waitFor(() => expect(bar()).toContain("Approvals"));
  queryClient.setQueryData(["customers"], ["someone's dues"]);
  await act(async () => session.setBranch("b1"));

  await act(async () => session.end());
  expect(queryClient.getQueryCache().getAll().filter((q) => q.state.data !== undefined)).toEqual([]);
  expect(await screen.findByRole("button", { name: "Sign in" })).toBeTruthy();

  serve(standardRoles.salesRep, "WHOLESALE");
  const before = asked("/auth/me");
  await act(async () => session.start({ ...answer(5), user: { ...answer(5).user, id: "u2", fullName: "Second Person" } }, "9876543210"));
  expect(await screen.findByText(/, Second$/)).toBeTruthy();
  await waitFor(() => expect(bar()).toEqual(["Home", "Route", "Collect", "My day", "More"]));
  expect(asked("/auth/me")).toBeGreaterThan(before);
  expect(session.branchId()).toBeNull();
  expect(queryClient.getQueryData(["customers"])).toBeUndefined();
});

test("a session the server ends clears the data too", async () => {
  queryClient.setQueryData(["customers"], ["dues"]);
  await session.end("Your session has ended. Please sign in again.");
  expect(queryClient.getQueryData(["customers"])).toBeUndefined();
});

test("asks for the branch once, only active ones, and sends the choice", async () => {
  serve(standardRoles.owner, "RETAIL", [branch("b1", "Anna Nagar"), branch("b2", "Velachery"), branch("b3", "Closed shop", false)]);
  await openAt("/");
  expect(await screen.findByText("Choose your branch")).toBeTruthy();
  expect(screen.queryByText("Closed shop")).toBeNull();
  await fireEvent.press(screen.getByRole("button", { name: /Velachery/ }));
  expect(await screen.findByText(/ · Velachery$/)).toBeTruthy();
  expect(screen.queryByText("Choose your branch")).toBeNull();
  expect(session.branchId()).toBe("b2");
  await act(async () => session.setBranch(ALL_BRANCHES));
  expect(await screen.findByText(/ · All branches$/)).toBeTruthy();
  expect(session.branchId()).toBeNull();
});

test("without the permission to see branches, they are not asked for", async () => {
  serve(standardRoles.billingOperator);
  await openAt("/more");
  expect(await screen.findByText("My account")).toBeTruthy();
  expect(asked("/branches")).toBe(0);
});

test("without a connection the menu is the one from last time, and says so", async () => {
  serve(standardRoles.billingOperator);
  await openAt("/");
  await waitFor(() => expect(bar()).toContain("New bill"));
  server.mockRejectedValue(new TypeError("Network request failed"));
  await act(async () => void (await queryClient.resetQueries()));
  expect(await screen.findByText(/^No connection. This was saved just now.$/)).toBeTruthy();
  expect(bar()).toContain("New bill");
});

test("what waits is shown under More, can be removed, and is named before signing out", async () => {
  serve(standardRoles.salesRep, "WHOLESALE");
  const menu = server.getMockImplementation()!;
  let refused = false;
  server.mockImplementation(async (url, init) => {
    if (!url.includes("/field-sales/visits")) return menu(url, init);
    if (refused) return json(409, { code: "FIELD_RATE_CHANGED", detail: "A rate changed since the customer saw it." });
    throw new TypeError("Network request failed");
  });
  await openAt("/more");
  expect(await screen.findByText("Nothing is waiting")).toBeTruthy();
  const order = { customerId: "c1", visitedAt: "2027-01-02T10:00:00Z", outcome: "CLOSED" };
  await act(async () => void (await outbox.submit("visit", { id: "d1", label: "Anbu Medicals", body: order })));
  expect(screen.getByText("1 waiting")).toBeTruthy();
  expect(bar()).toContain("More");

  refused = true;
  await fireEvent.press(screen.getByRole("button", { name: /Waiting to be sent/ }));
  await fireEvent.press(screen.getByRole("button", { name: "Send now" }));
  expect(await screen.findByText("A rate changed since the customer saw it.")).toBeTruthy();
  expect(screen.getByText("1 needs attention")).toBeTruthy();

  await fireEvent.press(screen.getByRole("button", { name: "Remove: Anbu Medicals" }));
  await fireEvent.press(screen.getByRole("button", { name: "Keep it" }));
  await fireEvent.press(screen.getByRole("button", { name: "Close" }));
  expect(bar()).toContain("More, needs attention");

  await fireEvent.press(screen.getByRole("button", { name: /My account/ }));
  await fireEvent.press(await screen.findByRole("button", { name: "Sign out" }));
  expect(screen.getByText("Not sent yet: 1. What is not sent stays on this phone, and goes when you sign in here again.")).toBeTruthy();
  expect(session.get().status).toBe("signedIn");
  await act(async () => outbox.remove("d1"));
});
