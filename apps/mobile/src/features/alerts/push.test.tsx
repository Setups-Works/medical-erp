import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { renderRouter } from "expo-router/testing-library";
import { AppState } from "react-native";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { answer, json, keychain } from "../../../tests/support/phone";
import { standardRoles } from "../../../tests/support/roles";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-local-authentication", () => ({ hasHardwareAsync: jest.fn(async () => false), isEnrolledAsync: jest.fn(async () => false), authenticateAsync: jest.fn() }));
jest.mock("@/theme/fonts", () => ({ ...jest.requireActual("@/theme/fonts"), fontFiles: {} }));
jest.mock("@/config/env", () => ({ env: { ...jest.requireActual("@/config/env").env, apiUrl: "https://api.example", easProjectId: "01234567-89ab-cdef-0123-456789abcdef" } }));

type Push = { permission: object; answer: object; started: string | null; stopped: number; asked: number; tap(link: string): void; moved(token: string): void };
const phone = (globalThis as unknown as { mockPhone: { expoGo: boolean; push: Push; newPush(given?: object): Push } }).mockPhone;

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
let registered: boolean;
let available: boolean;
let permissions: string[];
const sent = (method: string) => server.mock.calls.filter(([url, init]) => url.endsWith("/push-phone") && init.method === method);
const press = (name: string) => fireEvent.press(screen.getByRole("button", { name }));
const open = () => renderRouter("./app", { initialUrl: "/" });
const signIn = () => session.start(answer(1), "owner@shop.example");
const TURN_ON = "Turn on notifications";

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity, staleTime: 30_000 }, mutations: { gcTime: Infinity } });
  await session.end();
  keychain.clear();
  phone.expoGo = false;
  phone.newPush();
  [registered, available, permissions] = [false, true, standardRoles.owner];
  server.mockReset().mockImplementation(async (url, init) => {
    if (url.endsWith("/push-phone")) {
      if (init.method === "DELETE") {
        registered = false;
        return json(204);
      }
      if (init.method === "PUT") registered = true;
      return json(200, { available, registered });
    }
    if (url.includes("/auth/me")) return json(200, { permissions });
    if (url.includes("/me/edition")) return json(200, { code: "RETAIL" });
    if (url.includes("/branches")) return json(200, { items: [] });
    if (url.includes("/app/refresh")) return json(200, answer(2));
    return json(204);
  });
  globalThis.fetch = server as unknown as typeof fetch;
  await signIn();
});
afterEach(async () => {
  await act(async () => session.end());
});

test("Home asks once, and only then does the phone ask", async () => {
  await open();
  await screen.findByText(/It never shows a name or an amount/);
  expect(phone.push.asked).toBe(0);
  await press(TURN_ON);
  await waitFor(() => expect(sent("PUT")).toHaveLength(1));
  expect(JSON.parse(String(sent("PUT")[0]![1].body))).toEqual({ token: "ExponentPushToken[phone-one-1]", platform: "IOS" });
  await waitFor(() => expect(screen.queryByText(/It never shows a name or an amount/)).toBeNull());
  expect(await screen.findByText("Notifications are on.")).toBeTruthy();
});

test("Not now is remembered, and My account still turns it on and off", async () => {
  await open();
  await screen.findByText(/It never shows a name or an amount/);
  await press("Not now");
  await waitFor(() => expect(screen.queryByRole("button", { name: "Not now" })).toBeNull());
  await fireEvent.press(screen.getByRole("tab", { name: "More" }));
  await fireEvent.press(await screen.findByText("My account"));
  await fireEvent.press(await screen.findByRole("button", { name: TURN_ON }));
  await fireEvent.press(await screen.findByRole("button", { name: "Turn off notifications" }));
  await waitFor(() => expect(sent("DELETE")).toHaveLength(1));
  expect(await screen.findByRole("button", { name: TURN_ON })).toBeTruthy();
  expect(phone.push.stopped).toBe(1);
});

test("a phone that says no points to its settings, and works once it is allowed there", async () => {
  phone.push.answer = { granted: false, canAskAgain: false };
  const change = jest.mocked(AppState.addEventListener); // React Native's own mock
  change.mockClear();
  await open();
  await screen.findByText(/It never shows a name or an amount/);
  await press(TURN_ON);
  expect(await screen.findByText(/Your phone doesn't allow notifications/)).toBeTruthy();
  expect(sent("PUT")).toHaveLength(0);
  phone.push.permission = { granted: true, canAskAgain: true };
  await act(async () => change.mock.calls.forEach(([, f]) => f("active")));
  await waitFor(() => expect(sent("PUT")).toHaveLength(1));
});

test("every sign-in tells the server again, a new address too, and signing out stops this phone", async () => {
  await open();
  await screen.findByText(/It never shows a name or an amount/);
  await press(TURN_ON);
  await waitFor(() => expect(sent("PUT")).toHaveLength(1));
  await act(async () => phone.push.moved("ExponentPushToken[phone-one-1]"));
  expect(sent("PUT")).toHaveLength(1);
  await act(async () => phone.push.moved("ExponentPushToken[phone-one-2]"));
  await waitFor(() => expect(sent("PUT")).toHaveLength(2));
  await act(async () => session.end());
  await waitFor(() => expect(phone.push.stopped).toBe(1));
  await act(async () => signIn());
  await waitFor(() => expect(sent("PUT")).toHaveLength(3));
});

test("somebody else on the same phone is asked for themselves", async () => {
  keychain.set([...keychain.keys()][0]!.replace("session", "push"), JSON.stringify({ person: "u2", on: true }));
  await open();
  await screen.findByText(/It never shows a name or an amount/);
  expect(sent("PUT")).toHaveLength(0);
});

test("the tap that starts the app opens the approvals", async () => {
  phone.push.started = "/admin/approvals/?type=discount";
  await open();
  await waitFor(() => expect(screen).toHavePathname("/approvals"));
  expect(phone.push.started).toBeNull();
});

test("a tap waits while the app is locked", async () => {
  await open();
  await screen.findByText(/^Good /);
  await act(async () => session.lock());
  await act(async () => phone.push.tap("/inventory/low-stock"));
  expect(screen).toHavePathname("/home");
  await act(async () => session.unlock());
  await waitFor(() => expect(screen).toHavePathname("/stock"));
});

test("the person who asked gets to their own request", async () => {
  permissions = standardRoles.billingOperator;
  await open();
  await screen.findByText(/^Good /);
  await act(async () => phone.push.tap("/admin/approvals/?type=discount"));
  await waitFor(() => expect(screen).toHavePathname("/approvals"));
});

test("a tap on something this person can't open goes to Home", async () => {
  permissions = standardRoles.salesRep;
  await open();
  await screen.findByText(/^Good /);
  await act(async () => phone.push.tap("/admin/approvals/?type=discount"));
  await waitFor(() => expect(screen).toHavePathname("/home"));
});

test("nothing is offered while Marunthagam can't send, or in Expo Go", async () => {
  available = false;
  await open();
  await screen.findByText(/^Good /);
  await waitFor(() => expect(sent("GET")).toHaveLength(1));
  expect(screen.queryByText(/It never shows a name or an amount/)).toBeNull();
});

test("Expo Go never loads the library", async () => {
  phone.expoGo = true;
  await open();
  await screen.findByText(/^Good /);
  await fireEvent.press(screen.getByRole("tab", { name: "More" }));
  await fireEvent.press(await screen.findByText("My account"));
  expect(await screen.findByText(/can’t notify you while it is closed/)).toBeTruthy();
  expect(sent("GET")).toHaveLength(0);
});
