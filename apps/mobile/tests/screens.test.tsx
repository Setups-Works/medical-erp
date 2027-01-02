import { act, screen, waitFor } from "@testing-library/react-native";
import { renderRouter } from "expo-router/testing-library";
import { MENU, SCREENS } from "@/access/menu";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { dropCopiesOfOthers } from "@/offline/copies";
import { answer, json, keychain } from "./support/phone";

// Every screen in `SCREENS` is opened here by itself, so a new one is covered the day it is added.
jest.mock("expo-secure-store", () => jest.requireActual("./support/phone").secureStoreMock());
jest.mock("expo-local-authentication", () => ({ hasHardwareAsync: jest.fn(async () => false), isEnrolledAsync: jest.fn(async () => false), authenticateAsync: jest.fn() }));
jest.mock("@/theme/fonts", () => ({ ...jest.requireActual("@/theme/fonts"), fontFiles: {} }));

const permissions = [...new Set(MENU.flatMap((e) => e.permissions))];
const server = jest.fn<Promise<Response>, [string, RequestInit]>();
const errors = jest.spyOn(console, "error");

/** `up`: the menu loads and every other question gets `rest`. */
const serve = (rest: () => Promise<Response>) =>
  server.mockImplementation(async (url) => {
    if (url.includes("/auth/me")) return json(200, { permissions });
    if (url.includes("/me/edition")) return json(200, { code: "BOTH" });
    if (url.includes("/app/refresh")) return json(200, answer(2));
    return rest();
  });

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity, staleTime: 30_000 }, mutations: { gcTime: Infinity } });
  keychain.clear();
  await session.end();
  await dropCopiesOfOthers();
  server.mockReset();
  errors.mockClear();
  globalThis.fetch = server as unknown as typeof fetch;
});
afterEach(async () => {
  await act(async () => session.end());
});

const path = (name: string) => (name === "index" ? "/" : name === "[...screen]" ? MENU.find((e) => !e.built)?.route : `/${name.replace(/\/index$/, "").replace(/\[\w+\]/g, "0192f0c0-0000-7000-8000-000000000001")}`);
const CASES = SCREENS.flatMap((name) => (path(name) ? [[name, path(name)!] as const] : []));

async function opens(url: string) {
  await renderRouter("./app", { initialUrl: url });
  // The bar is there and the screen has words of its own.
  await waitFor(() => expect(screen.getAllByRole("tab").length).toBeGreaterThan(2));
  await act(async () => jest.advanceTimersByTimeAsync(500)); // The router's test clock stands still by itself.
  expect(screen.queryByText(/Something went wrong on this screen/)).toBeNull();
  expect(screen.queryByText(/This page isn't in the app/)).toBeNull();
  expect(screen.queryByText(/You don't have permission/)).toBeNull();
  expect(screen.getAllByRole("header").length).toBeGreaterThan(0);
  expect(errors.mock.calls.map(([first]) => String(first))).toEqual([]);
}

describe.each(CASES)("%s", (_, url) => {
  beforeEach(() => session.start(answer(1), "owner@shop.example"));

  test("opens", async () => {
    serve(async () => json(200, { items: [] }));
    await opens(url);
  });

  test("opens when the server fails", async () => {
    serve(async () => json(503, {}));
    await opens(url);
  });

  test("opens without a connection", async () => {
    serve(async () => {
      throw new TypeError("Network request failed");
    });
    await opens(url);
  });
});

test.each(["/login", "/signup", "/kit"])("%s opens with nobody signed in", async (url) => {
  serve(async () => json(401, {}));
  await renderRouter("./app", { initialUrl: url });
  await waitFor(() => expect(screen.getAllByRole("button").length).toBeGreaterThan(0));
  expect(screen.queryByText(/Something went wrong on this screen/)).toBeNull();
});
