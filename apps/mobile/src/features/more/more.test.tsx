import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { renderRouter } from "expo-router/testing-library";
import { Appearance } from "react-native";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { openLanguage } from "@/language/language";
import { dropCopiesOfOthers } from "@/offline/copies";
import { chooseTheme, openTheme } from "@/theme/choice";
import { languageAnswer, sessionsAnswer } from "../../../tests/support/more";
import { answer, json, keychain } from "../../../tests/support/phone";
import { standardRoles } from "../../../tests/support/roles";
import { roleWords } from "./roleWords";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-local-authentication", () => ({ hasHardwareAsync: jest.fn(async () => false), isEnrolledAsync: jest.fn(async () => false), authenticateAsync: jest.fn() }));
jest.mock("@/theme/fonts", () => ({ ...jest.requireActual("@/theme/fonts"), fontFiles: {} }));

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
const setScheme = jest.spyOn(Appearance, "setColorScheme");
let own: string | null = null;
let sessions = sessionsAnswer();
let refuse: RegExp | null = null;

function serve(permissions: readonly string[] = standardRoles.owner) {
  server.mockImplementation(async (url, init) => {
    const call = `${init.method} ${url.replace(/^.*\/api\/v1/, "")}`;
    if (refuse?.test(call)) return json(500, {});
    if (call.startsWith("GET /auth/me")) return json(200, { permissions, roles: ["OWNER", "BILLING_OPERATOR"] });
    if (call.startsWith("GET /me/edition")) return json(200, { code: "RETAIL", businessName: "Sample Medicals" });
    if (call.startsWith("PUT /me/language")) own = JSON.parse(String(init.body)).language ?? null;
    if (call.includes("/me/language")) return json(200, languageAnswer(own));
    if (call.startsWith("GET /auth/sessions")) return json(200, { items: sessions });
    if (call.startsWith("DELETE /auth/sessions/")) {
      sessions = sessions.filter((s) => !call.endsWith(s.id));
      return json(204);
    }
    if (call.includes("/app/refresh")) return json(200, answer(2));
    return json(200, { items: [] });
  });
}
const openAt = (initialUrl: string) => renderRouter("./app", { initialUrl });
const press = async (name: string | RegExp) => fireEvent.press(await screen.findByRole("button", { name }));
const noConnection = () => server.mockRejectedValue(new TypeError("Network request failed"));

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity, staleTime: 30_000 }, mutations: { gcTime: Infinity } });
  keychain.clear();
  await session.end();
  await dropCopiesOfOthers();
  await openLanguage();
  chooseTheme("auto");
  setScheme.mockClear();
  own = null;
  refuse = null;
  sessions = sessionsAnswer();
  server.mockReset();
  serve();
  globalThis.fetch = server as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
});
afterEach(async () => {
  await act(async () => session.end());
});

test("says who this is, and lists what is not in the bar by group", async () => {
  await openAt("/more");
  expect(await screen.findByText("Owner, Billing operator · Sample Medicals")).toBeTruthy();
  expect(screen.getByText("Test Owner")).toBeTruthy();
  expect(screen.getByText("Buy and stock")).toBeTruthy();
  expect(screen.getByRole("button", { name: /Suppliers/ })).toBeTruthy();
  // In the bar, so not here too.
  expect(screen.queryByRole("button", { name: /^Approvals/ })).toBeNull();
});

test("a person's roles in words", () => {
  expect(roleWords(["BILLING_OPERATOR", "OWNER"])).toBe("Billing operator, Owner");
  expect(roleWords(undefined)).toBe("");
});

test("another language draws the whole app in it, and is there when the app opens without a connection", async () => {
  await openAt("/more");
  await press(/^Language/);
  await press("தமிழ்");
  expect(await screen.findByRole("tab", { name: "முகப்பு" })).toBeTruthy();
  expect(screen.getByText("இந்த போன்")).toBeTruthy();
  expect(own).toBe("TA");
  await waitFor(() => expect([...keychain].find(([k]) => k.includes("language"))?.[1]).toContain("TA"));

  noConnection();
  await screen.unmount();
  queryClient.clear();
  await openLanguage();
  await openAt("/more");
  expect(await screen.findByText("இந்த போன்")).toBeTruthy();

  // The next person's sign-in is in English.
  await act(async () => session.end());
  expect(await screen.findByText("Email or mobile")).toBeTruthy();
});

test("back to the business's language, and a failure is said and changes nothing", async () => {
  own = "HI";
  await openAt("/more");
  await press(/^भाषा/);
  refuse = /^PUT/;
  await press("English");
  expect(await screen.findByRole("alert")).toBeTruthy();
  expect(own).toBe("HI");
  refuse = null;
  await press(/व्यवसाय/);
  expect(await screen.findByText("This phone")).toBeTruthy();
  expect(own).toBeNull();
});

test("light or dark is this phone's own choice and stays", async () => {
  await openAt("/more");
  await press(/^Light or dark/);
  await press("Dark");
  expect(setScheme).toHaveBeenLastCalledWith("dark");
  expect(await screen.findByText("Dark")).toBeTruthy();
  setScheme.mockClear();
  await act(openTheme);
  expect(setScheme).toHaveBeenLastCalledWith("dark");
  await press(/^Light or dark/);
  await press("Same as the phone");
  expect(setScheme).toHaveBeenLastCalledWith("auto");
});

test("signs one device out, then all the others, never this phone", async () => {
  await openAt("/devices");
  expect(await screen.findByText("Marunthagam app on iPhone")).toBeTruthy();
  expect(screen.getByText("This session")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Sign out Marunthagam app on iPhone" })).toBeNull();
  await press("Sign out Chrome on Windows");
  await waitFor(() => expect(screen.queryByText("Chrome on Windows")).toBeNull());
  expect(screen.getByText("Firefox on Linux")).toBeTruthy();
  await press("Sign out all other sessions");
  await waitFor(() => expect(screen.queryByText("Firefox on Linux")).toBeNull());
  expect(screen.queryByRole("button", { name: "Sign out all other sessions" })).toBeNull();
  expect(sessions.map((s) => s.id)).toEqual(["s1"]);
});

test("does not offer to end the others when the server does not say which one this phone is", async () => {
  sessions = sessions.map((s) => ({ ...s, current: false }));
  await openAt("/devices");
  expect(await screen.findByText("Chrome on Windows")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Sign out all other sessions" })).toBeNull();
});

test("the devices say when they can't be loaded or ended", async () => {
  refuse = /auth\/sessions/;
  await openAt("/devices");
  expect(await screen.findByRole("alert")).toBeTruthy();
  refuse = /^DELETE/;
  await press("Try again");
  await press("Sign out Chrome on Windows");
  expect(await screen.findByRole("alert")).toBeTruthy();
  expect(screen.getByText("Chrome on Windows")).toBeTruthy();
});
