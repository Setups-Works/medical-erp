import type { ErrorEvent } from "@sentry/react-native";
import { fireEvent, screen } from "@testing-library/react-native";
import { Text } from "react-native";
import { renderScreen } from "../../tests/support/render";
import { CrashBoundary } from "./CrashBoundary";
import { reportCrash, startCrashReports } from "./report";
import { scrub } from "./scrub";

const mockInit = jest.fn();
const mockCapture = jest.fn();
jest.mock("@sentry/react-native", () => ({ init: mockInit, captureException: mockCapture }));
jest.mock("@/config/env", () => ({ env: { profile: "production", sentryDsn: "https://key@example.test/1" } }));
const phone = (globalThis as unknown as { mockPhone: { expoGo: boolean } }).mockPhone;
const dev = globalThis as unknown as { __DEV__: boolean };
afterEach(() => {
  dev.__DEV__ = true;
  phone.expoGo = false;
  jest.clearAllMocks();
});

test("nothing personal leaves the phone", () => {
  const SECRETS = ["Kumar", "9876543210", "4250", "Metformin", "token-abc", "10.0.0.7", "owner@shop.example", "0192-id"];
  const event = {
    type: undefined,
    event_id: "e1",
    platform: "javascript",
    level: "fatal",
    release: "app@1.0.0+7",
    message: "Bill of Kumar",
    logentry: { message: "Kumar 9876543210" },
    transaction: "/customers/0192-id",
    server_name: "Kumar's iPhone",
    user: { id: "0192-id", email: "owner@shop.example", ip_address: "10.0.0.7" },
    request: { url: "https://api.example/customers?q=Kumar", headers: { Authorization: "Bearer token-abc" }, data: "4250" },
    breadcrumbs: [{ message: "tapped Kumar", data: { body: "Metformin" } }],
    extra: { bill: { name: "Kumar", total: "4250" } },
    fingerprint: ["Kumar"],
    modules: { a: "token-abc" },
    tags: { screen: "customers", customer: "Kumar" },
    contexts: { os: { name: "iOS", version: "27.1" }, device: { model: "iPhone18,1", name: "Kumar's iPhone", id: "0192-id" }, state: { value: "Metformin" }, app: { view_names: ["Kumar"] } },
    exception: {
      values: [
        { type: "Error", value: "No stock of Metformin for Kumar", stacktrace: { frames: [{ filename: "/var/Kumar/main.jsbundle", abs_path: "/var/Kumar/main.jsbundle", function: "save", lineno: 1, colno: 42, vars: { name: "Kumar" }, context_line: "'Kumar'", in_app: true }] } },
        { type: "Kumar 9876543210", value: "9876543210 is not a function" },
        { type: "TypeError", value: "Cannot read property 'total' of undefined", mechanism: { type: "onerror", handled: false, data: { name: "Kumar" } } },
      ],
    },
  } as unknown as ErrorEvent;
  const sent = scrub(event);
  const text = JSON.stringify(sent);
  for (const secret of SECRETS) expect(text).not.toContain(secret);
  // And still enough to find the fault.
  expect(sent).toMatchObject({ release: "app@1.0.0+7", tags: { screen: "customers" }, contexts: { os: { name: "iOS", version: "27.1" }, device: { model: "iPhone18,1" } } });
  expect(sent.exception?.values?.[0]?.stacktrace?.frames?.[0]).toEqual({ filename: "main.jsbundle", function: "save", lineno: 1, colno: 42, in_app: true });
  expect(sent.exception?.values?.map((e) => e.type)).toEqual(["Error", "Error", "TypeError"]);
  expect(sent.exception?.values?.[2]?.value).toBe("Cannot read property 'total' of undefined");
});

test("reports only from our own builds, and only through the scrubber", () => {
  startCrashReports();
  dev.__DEV__ = false;
  phone.expoGo = true;
  startCrashReports();
  reportCrash(new Error("x"), "stock");
  expect(mockInit).not.toHaveBeenCalled();
  expect(mockCapture).not.toHaveBeenCalled();

  phone.expoGo = false;
  startCrashReports();
  const options = mockInit.mock.calls[0]![0];
  expect(options).toMatchObject({ beforeSend: scrub, maxBreadcrumbs: 0, sendDefaultPii: false, attachScreenshot: false });
  expect(options.integrations([{ name: "Breadcrumbs" }, { name: "Dedupe" }, { name: "HttpClient" }])).toEqual([{ name: "Dedupe" }]);
});

test("a broken screen says so, is reported by its menu key, and opens again", async () => {
  dev.__DEV__ = false;
  jest.spyOn(console, "error").mockImplementation(() => undefined);
  let broken = true;
  const Bill = () => {
    if (broken) throw new Error("Bill of Kumar");
    return <Text>The bill</Text>;
  };
  await renderScreen(
    <CrashBoundary screen="bill">
      <Bill />
    </CrashBoundary>,
  );
  expect(screen.getByText(/Something went wrong on this screen/)).toBeTruthy();
  expect(mockCapture).toHaveBeenCalledWith(expect.any(Error), expect.objectContaining({ tags: { screen: "bill" } }));
  broken = false;
  await fireEvent.press(screen.getByRole("button", { name: "Try again" }));
  expect(screen.getByText("The bill")).toBeTruthy();
});
