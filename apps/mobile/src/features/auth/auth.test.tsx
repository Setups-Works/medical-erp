import { QueryClientProvider } from "@tanstack/react-query";
import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import * as LocalAuthentication from "expo-local-authentication";
import { router } from "expo-router";
import { Text } from "react-native";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { AccountScreen } from "@/features/account/AccountScreen";
import { SignOutSection } from "@/features/account/SignOutSection";
import { answer, json, keychain } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { LoginScreen } from "./LoginScreen";
import { SessionGate } from "./SessionGate";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-local-authentication", () => ({ hasHardwareAsync: jest.fn(async () => true), isEnrolledAsync: jest.fn(async () => true), authenticateAsync: jest.fn(async () => ({ success: true })) }));
jest.mock("expo-router", () => ({ router: { push: jest.fn() } }));

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
const show = (ui: React.ReactElement) => renderScreen(<QueryClientProvider client={queryClient}>{ui}</QueryClientProvider>);
const press = (name: string) => fireEvent.press(screen.getByRole("button", { name }));
const type = (label: string, text: string) => fireEvent.changeText(screen.getByLabelText(label), text);
const callsTo = (end: string) => server.mock.calls.filter(([url]) => url.endsWith(end));

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity }, mutations: { gcTime: Infinity } });
  queryClient.clear();
  await session.end();
  keychain.clear();
  server.mockReset().mockImplementation(async () => json(200, {}));
  globalThis.fetch = server as unknown as typeof fetch;
});
afterEach(() => jest.restoreAllMocks());

test("signs in with a mobile number, sent the way the server wants it", async () => {
  server.mockResolvedValue(json(200, answer(1)));
  await show(<LoginScreen />);
  await type("Email or mobile", "+91 98765 43210");
  await type("Password", "right-password");
  await press("Sign in");
  await waitFor(() => expect(session.get().status).toBe("signedIn"));
  expect(JSON.parse(String(callsTo("/auth/app/login")[0]![1].body))).toEqual({ identifier: "9876543210", password: "right-password" });
});

test("checks the fields first, then shows the server's words and clears the password", async () => {
  await show(<LoginScreen />);
  await press("Sign in");
  expect(await screen.findByText("Enter your email or mobile number.")).toBeTruthy();
  expect(server).not.toHaveBeenCalled();

  server.mockResolvedValue(json(401, { code: "AUTH_INVALID_CREDENTIALS", detail: "Email, mobile or password is wrong." }));
  await type("Email or mobile", "owner@shop.example");
  await type("Password", "wrong");
  await press("Sign in");
  expect(await screen.findByText("Email, mobile or password is wrong.")).toBeTruthy();
  expect(screen.getByLabelText("Password").props.value).toBe("");
});

test("says what to do when the sign-in needs a passkey, or there is no connection", async () => {
  await show(<LoginScreen />);
  await type("Email or mobile", "owner@shop.example");
  await type("Password", "right-password");
  server.mockResolvedValueOnce(json(401, { code: "AUTH_STEP_UP_REQUIRED", detail: "Confirm it is you with your passkey." }));
  await press("Sign in");
  expect(await screen.findByText(/the app can't use one yet/)).toBeTruthy();
  await type("Password", "right-password");
  server.mockRejectedValueOnce(new TypeError("Network request failed"));
  await press("Sign in");
  expect(await screen.findByText(/Check the internet connection/)).toBeTruthy();
});

test("a server older than the app is named as the reason, not the password or the session", async () => {
  await show(<LoginScreen />);
  await type("Email or mobile", "owner@shop.example");
  await type("Password", "right-password");
  server.mockResolvedValueOnce(new Response(null, { status: 401 }));
  await press("Sign in");
  expect(await screen.findByText(/The Marunthagam server must be updated/)).toBeTruthy();
  expect(screen.queryByText(/session has ended/)).toBeNull();
});

test("a locked app opens with the fingerprint and keeps the screen below", async () => {
  await session.start(answer(1), "owner@shop.example");
  session.setBiometrics(true);
  await show(<SessionGate><Text>Half-made bill</Text></SessionGate>);
  jest.mocked(LocalAuthentication.authenticateAsync).mockResolvedValueOnce({ success: false, error: "user_cancel" });
  await act(async () => session.lock());
  expect(await screen.findByText("That didn’t work. Try again, or use your password.")).toBeTruthy();
  expect(screen.getByText("Half-made bill", { includeHiddenElements: true })).toBeTruthy();
  await press("Use fingerprint or face");
  await waitFor(() => expect(session.get().status).toBe("signedIn"));
  expect(screen.queryByTestId("lock-screen")).toBeNull();
});

test("the fingerprint does not bring back a session the server has ended", async () => {
  await session.start(answer(1), "owner@shop.example");
  session.setBiometrics(true);
  session.lock();
  server.mockResolvedValue(json(401, { code: "AUTH_SESSION_IDLE", detail: "You were signed out after being away for a while. Please sign in again." }));
  await show(<SessionGate><Text>Below</Text></SessionGate>);
  await waitFor(() => expect(session.get()).toMatchObject({ status: "signedOut", notice: expect.stringContaining("away for a while") }));
});

test("unlocks with the password alone, and ends the session from before", async () => {
  await session.start(answer(1), "owner@shop.example");
  session.lock();
  await show(<SessionGate><Text>Below</Text></SessionGate>);
  expect(screen.queryByLabelText("Email or mobile")).toBeNull();
  expect(screen.queryByRole("button", { name: "Use fingerprint or face" })).toBeNull();
  server.mockImplementation(async (url) => (url.endsWith("/app/login") ? json(200, answer(7)) : json(204)));
  await type("Password", "right-password");
  await press("Unlock");
  await waitFor(() => expect(session.get().status).toBe("signedIn"));
  await waitFor(() => expect(callsTo("/auth/app/logout")).toHaveLength(1));
  expect(String(callsTo("/auth/app/logout")[0]![1].body)).toContain("refresh-1");
  expect(session.refreshTokenToEnd()).toBe("refresh-7");
});

test("someone else can sign in on a locked phone, after a question", async () => {
  await session.start(answer(1), "owner@shop.example");
  session.lock();
  await show(<SessionGate><Text>Below</Text></SessionGate>);
  await press("Sign in as someone else");
  expect(session.get().status).toBe("locked");
  await press("Sign out");
  await waitFor(() => expect(session.get().status).toBe("signedOut"));
});

test("signing out clears this phone even without a connection", async () => {
  await session.start(answer(1), "owner@shop.example");
  await show(<SignOutSection />);
  queryClient.setQueryData(["someone's data"], 1);
  server.mockRejectedValue(new TypeError("Network request failed"));
  await press("Sign out");
  await waitFor(() => expect(session.get().status).toBe("signedOut"));
  // The key of the encrypted database may stay: it opens nothing of theirs to anybody else.
  expect([...keychain.keys()].filter((k) => k.includes("session"))).toEqual([]);
  expect(queryClient.getQueryData(["someone's data"])).toBeUndefined();
});

test("sign out everywhere needs the server's answer", async () => {
  await session.start(answer(1), "owner@shop.example");
  await show(<SignOutSection />);
  server.mockRejectedValueOnce(new TypeError("Network request failed"));
  await press("Sign out everywhere");
  await press("Sign out of all devices");
  expect(await screen.findByText(/Can't reach Marunthagam/)).toBeTruthy();
  expect(session.get().status).toBe("signedIn");
  server.mockImplementation(async () => json(204));
  await press("Sign out everywhere");
  await press("Sign out of all devices");
  await waitFor(() => expect(session.get().status).toBe("signedOut"));
});

test("fingerprint unlock is turned on only after the phone has recognised the person", async () => {
  await session.start(answer(1), "owner@shop.example");
  await show(<AccountScreen />);
  const button = await screen.findByRole("button", { name: "Unlock with fingerprint or face" });
  jest.mocked(LocalAuthentication.authenticateAsync).mockResolvedValueOnce({ success: false, error: "not_available" });
  await fireEvent.press(button);
  expect(await screen.findByText("Couldn't turn it on. Try again.")).toBeTruthy();
  expect(session.get().biometrics).toBe(false);
  await fireEvent.press(button);
  await waitFor(() => expect(session.get().biometrics).toBe(true));
});

test("a forgotten password: the link goes to the email already typed, and the answer never says whether it has an account", async () => {
  await show(<LoginScreen />);
  await type("Email or mobile", "owner@shop.example");
  await press("Forgot password?");
  expect(screen.getByLabelText("Email").props.value).toBe("owner@shop.example");
  server.mockRejectedValueOnce(new TypeError("Network request failed"));
  await press("Send reset link");
  expect(await screen.findByText(/Check the internet connection/)).toBeTruthy();
  server.mockResolvedValue(json(202, {}));
  await press("Send reset link");
  expect(await screen.findByText(/^If owner@shop.example has a Marunthagam account, a reset link is on its way/)).toBeTruthy();
  expect(JSON.parse(String(callsTo("/auth/password/forgot")[1]![1].body))).toEqual({ email: "owner@shop.example" });
  await press("Back to sign in");
  expect(screen.queryByText("Reset your password")).toBeNull();
});

test("a forgotten password needs an email: a mobile number is not taken over, and the field is checked first", async () => {
  await show(<LoginScreen />);
  await type("Email or mobile", "98765 43210");
  await press("Forgot password?");
  expect(screen.getByLabelText("Email").props.value).toBe("");
  await type("Email", "not-an-email");
  await press("Send reset link");
  expect(await screen.findByText("Enter a valid email address.")).toBeTruthy();
  expect(server).not.toHaveBeenCalled();
});

test("a locked phone offers the forgotten password too, for the person's own email", async () => {
  await session.start(answer(1), "9876543210");
  session.lock();
  await show(<SessionGate><Text>Below</Text></SessionGate>);
  await press("Forgot password?");
  expect(screen.getByLabelText("Email").props.value).toBe(answer(1).user?.email);
});

test("the sign-in screen opens the sign-up", async () => {
  await show(<LoginScreen />);
  await press("Create a new shop");
  expect(router.push).toHaveBeenCalledWith("/signup");
});
