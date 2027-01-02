import { QueryClientProvider } from "@tanstack/react-query";
import { screen, waitFor } from "@testing-library/react-native";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { answer, json } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { SetUpNote } from "./SetUpNote";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
const server = jest.fn<Promise<Response>, [string]>();

test.each([
  ["a new business", ["tenancy.onboarding.view"], false, true],
  ["a business at work", ["tenancy.onboarding.view"], true, false],
  ["a person who may not set it up", [], false, false],
])("%s", async (_, permissions, live, shown) => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity } });
  queryClient.clear();
  server.mockReset().mockImplementation(async (url) => json(200, url.includes("/auth/me") ? { permissions } : url.includes("/onboarding") ? { live } : { code: "RETAIL" }));
  globalThis.fetch = server as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
  await renderScreen(<QueryClientProvider client={queryClient}><SetUpNote /></QueryClientProvider>);
  // Settled: who may look is known, and the set-up was asked for when they may.
  await waitFor(() => expect(queryClient.getQueryData(["me"])).toBeTruthy());
  if (permissions.length) await waitFor(() => expect(queryClient.getQueryData(["onboarding"])).toEqual({ live }));
  if (shown) expect(await screen.findByText("Your shop is not set up yet")).toBeTruthy();
  else expect(screen.queryByText("Your shop is not set up yet")).toBeNull();
  expect(server.mock.calls.some(([url]) => url.includes("/onboarding"))).toBe(permissions.length > 0);
});
