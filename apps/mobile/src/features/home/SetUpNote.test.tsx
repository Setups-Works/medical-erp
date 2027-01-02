import { QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, screen, waitFor } from "@testing-library/react-native";
import { router } from "expo-router";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { answer, json } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { SetUpNote } from "./SetUpNote";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-router", () => ({ router: { navigate: jest.fn() }, useFocusEffect: jest.fn() }));
const server = jest.fn<Promise<Response>, [string]>();
const LOOK = "tenancy.onboarding.view";
const DO = "tenancy.onboarding.manage";
const steps = [{ code: "BUSINESS", available: true, status: "DONE" }, { code: "COMPANY", available: true, status: "DONE" }, { code: "LICENCES", available: true, status: "TODO" }];

test.each<[string, string[], boolean, RegExp | null]>([
  ["the owner of a new business goes on where they stopped", [LOOK, DO], false, /^Step 3 of 6: Drug licence$/],
  ["a person who may only look", [LOOK], false, /^Ask the business owner/],
  ["a business at work", [LOOK, DO], true, null],
  ["a person who may not see the set-up", [], false, null],
])("%s", async (_, permissions, live, shown) => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity } });
  queryClient.clear();
  server.mockReset().mockImplementation(async (url) => json(200, url.includes("/auth/me") ? { permissions } : url.includes("/onboarding") ? { live, steps } : { code: "RETAIL" }));
  globalThis.fetch = server as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
  await renderScreen(<QueryClientProvider client={queryClient}><SetUpNote /></QueryClientProvider>);
  // Settled: who may look is known, and the set-up was asked for when they may.
  await waitFor(() => expect(queryClient.getQueryData(["me"])).toBeTruthy());
  if (permissions.length) await waitFor(() => expect(queryClient.getQueryData(["onboarding"])).toMatchObject({ live }));
  if (shown) expect(await screen.findByText(shown)).toBeTruthy();
  else expect(screen.queryByText(/set up/i)).toBeNull();
  expect(server.mock.calls.some(([url]) => url.includes("/onboarding"))).toBe(permissions.length > 0);
  if (!permissions.includes(DO) || live) return;
  await fireEvent.press(screen.getByText("Set up my shop"));
  expect(router.navigate).toHaveBeenCalledWith("/setup");
});
