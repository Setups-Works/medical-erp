import { QueryClientProvider } from "@tanstack/react-query";
import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { startPage } from "@/features/setup/steps";
import { SIGNUP_STEPS, signupForm } from "@marunthagam/validation";
import { router } from "expo-router";
import { BackHandler } from "react-native";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { answer, json, keychain } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { SignupScreen } from "./SignupScreen";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-router", () => ({ router: { push: jest.fn(), back: jest.fn(), replace: jest.fn(), canGoBack: () => true } }));

const OPTIONS = { open: true, states: [{ code: "33", name: "Tamil Nadu", kind: "STATE" }, { code: "32", name: "Kerala", kind: "STATE" }], startOptions: ["TRIAL", "DEMO"], termsVersion: "2026-07", minPasswordLength: 12 };
const server = jest.fn<Promise<Response>, [string, RequestInit]>();
let signUp: () => Promise<Response>;
let signIn: () => Promise<Response>;
const press = (name: string | RegExp) => fireEvent.press(screen.getByRole("button", { name }));
const type = (label: string, text: string) => fireEvent.changeText(screen.getByLabelText(label), text);
const signUps = () => server.mock.calls.filter(([url]) => url.endsWith("/auth/signup")).map(([, init]) => ({ key: new Headers(init.headers).get("Idempotency-Key"), body: JSON.parse(String(init.body)) as Record<string, unknown> }));
const open = (options: object = OPTIONS) => {
  server.mockImplementation(async (url) => (url.endsWith("/signup/options") ? json(200, options) : url.endsWith("/auth/signup") ? signUp() : signIn()));
  return renderScreen(<QueryClientProvider client={queryClient}><SignupScreen /></QueryClientProvider>);
};

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity }, mutations: { gcTime: Infinity } });
  queryClient.clear();
  await session.end();
  keychain.clear();
  server.mockReset();
  jest.mocked(router.back).mockClear();
  globalThis.fetch = server as unknown as typeof fetch;
  signUp = async () => json(201, {});
  signIn = async () => json(200, answer(1));
});

async function fill() {
  await screen.findByText("Step 1 of 3: About you");
  await type("Your name", "Kavya Test");
  await type("Mobile", "98765 43210");
  await type("Email", "Owner@Shop.example");
  await type("Password", "a-long-password");
  await press("Continue");
  await screen.findByText("Step 2 of 3: Your business");
  await type("Business name", "Sample Medicals");
  await press(/^State:/);
  await press("Tamil Nadu");
  await press("Continue");
  await screen.findByText("Step 3 of 3: Get started");
  await fireEvent.press(screen.getByRole("checkbox"));
}

test("every field of the form is on exactly one step", () => {
  const fields = Object.keys(signupForm(1).shape).filter((f) => f !== "website");
  expect(SIGNUP_STEPS.flatMap((s) => [...s.fields]).sort()).toEqual(fields.sort());
});

test("creates the business as the web does, then signs in on this phone", async () => {
  await open();
  await fill();
  await press("Create account");
  await waitFor(() => expect(session.get()).toMatchObject({ status: "signedIn", identifier: "owner@shop.example" }));
  expect(startPage()).toBe("/setup"); // A new shop is set up first.
  expect(signUps()).toEqual([{ key: expect.stringMatching(/^[0-9a-f-]{36}$/), body: { ownerName: "Kavya Test", mobile: "9876543210", email: "owner@shop.example", password: "a-long-password", businessName: "Sample Medicals", stateCode: "33", startWith: "TRIAL", acceptedTermsVersion: "2026-07", website: "" } }]);
});

test("a step is left only when it is right, and the password rule is the server's", async () => {
  await open();
  await screen.findByText("At least 12 characters.");
  await type("Password", "short");
  await press("Continue");
  expect(await screen.findByText("Use at least 12 characters.")).toBeTruthy();
  expect(screen.getByText("Step 1 of 3: About you")).toBeTruthy();
});

test("a used email takes the person back to that field; the corrected form is a new sign-up", async () => {
  await open();
  await fill();
  signUp = async () => json(409, { code: "IDENTITY_EMAIL_TAKEN", detail: "This email already has an account." });
  await press("Create account");
  expect(await screen.findByText("This email already has an account.")).toBeTruthy();
  expect(screen.getByText("Step 1 of 3: About you")).toBeTruthy();
  signUp = async () => json(201, {});
  await type("Email", "second@shop.example");
  await press("Continue");
  await press("Continue");
  await press("Create account");
  await waitFor(() => expect(session.get().status).toBe("signedIn"));
  const [first, second] = signUps();
  expect(second!.key).not.toBe(first!.key);
});

test("no answer: the same sign-up is sent again, so there is never a second business", async () => {
  await open();
  await fill();
  signUp = async () => {
    throw new TypeError("Network request failed");
  };
  await press("Create account");
  expect(await screen.findByText(/Check the internet connection/)).toBeTruthy();
  signUp = async () => json(200, {});
  await press("Create account");
  await waitFor(() => expect(session.get().status).toBe("signedIn"));
  const [first, second] = signUps();
  expect(second).toEqual(first);
});

test("the account is made but signing in fails: it says so and goes back to the sign-in", async () => {
  await open();
  await fill();
  signIn = async () => json(503, {});
  await press("Create account");
  await waitFor(() => expect(router.back).toHaveBeenCalled());
  expect(session.get()).toMatchObject({ status: "signedOut", notice: "Your account is ready. Sign in with your email and password." });
});

test("Android's back button goes one step back and keeps what was typed", async () => {
  let pressed: Parameters<typeof BackHandler.addEventListener>[1] = () => false;
  jest.spyOn(BackHandler, "addEventListener").mockImplementation((_, handler) => {
    pressed = handler;
    return { remove: jest.fn() };
  });
  await open();
  await fill();
  await act(async () => void (pressed as () => void)());
  expect(screen.getByText("Step 2 of 3: Your business")).toBeTruthy();
  expect(screen.getByLabelText("Business name").props.value).toBe("Sample Medicals");
});

test("says when sign-up is closed, and offers to try again when the form does not load", async () => {
  await open({ ...OPTIONS, open: false });
  expect(await screen.findByText("Sign-up is closed right now")).toBeTruthy();
  server.mockResolvedValue(json(503, {}));
  await act(async () => void (await queryClient.resetQueries()));
  expect(await screen.findByRole("button", { name: "Try again" })).toBeTruthy();
});
