import { ApiError } from "@marunthagam/api-client";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, screen } from "@testing-library/react-native";
import { api } from "@/api/client";
import { env } from "@/config/env";
import { renderScreen } from "../../../tests/support/render";
import { StartScreen } from "./StartScreen";

const show = () =>
  renderScreen(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } })}>
      <StartScreen />
    </QueryClientProvider>,
  );

beforeEach(() => {
  env.apiUrl = "https://api.example.com";
});
afterEach(() => jest.restoreAllMocks());

test("says it is connected when the server answers", async () => {
  jest.spyOn(api, "get").mockResolvedValue({} as never);
  await show();
  expect(await screen.findByText("Connected to the server.")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Try again" })).toBeNull();
});

test("offers another try when the server can’t be reached", async () => {
  const get = jest.spyOn(api, "get").mockRejectedValueOnce(new ApiError(0, {})).mockResolvedValue({} as never);
  await show();
  await fireEvent.press(await screen.findByRole("button", { name: "Try again" }));
  expect(await screen.findByText("Connected to the server.")).toBeTruthy();
  expect(get).toHaveBeenCalledTimes(2);
});

test("says what to set when there is no server address", async () => {
  env.apiUrl = "";
  const get = jest.spyOn(api, "get");
  await show();
  expect(screen.getByText(/Set EXPO_PUBLIC_API_URL/)).toBeTruthy();
  expect(get).not.toHaveBeenCalled();
});
