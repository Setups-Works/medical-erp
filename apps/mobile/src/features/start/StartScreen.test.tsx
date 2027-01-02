import { ApiError } from "@marunthagam/api-client";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react-native";
import { DefaultTheme, ThemeProvider } from "expo-router";
import { SafeAreaProvider } from "react-native-safe-area-context";
import { api } from "@/api/client";
import { env } from "@/config/env";
import { StartScreen } from "./StartScreen";

const metrics = { frame: { x: 0, y: 0, width: 375, height: 812 }, insets: { top: 44, left: 0, right: 0, bottom: 34 } };

const show = () =>
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } })}>
      <ThemeProvider value={DefaultTheme}>
        <SafeAreaProvider initialMetrics={metrics}>
          <StartScreen />
        </SafeAreaProvider>
      </ThemeProvider>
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
  expect(screen.queryByRole("button")).toBeNull();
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
