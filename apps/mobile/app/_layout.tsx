import { QueryClientProvider } from "@tanstack/react-query";
import { useFonts } from "expo-font";
import { DarkTheme, DefaultTheme, ThemeProvider as NavigationTheme, SplashScreen, Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { useEffect } from "react";
import { queryClient } from "@/api/queryClient";
import { ThemeProvider, useTheme } from "@/theme/ThemeProvider";
import { fontFiles } from "@/theme/fonts";
import { ToastProvider } from "@/ui";

void SplashScreen.preventAutoHideAsync();

export default function RootLayout() {
  const [loaded, failed] = useFonts(fontFiles);
  const ready = loaded || !!failed; // without our fonts the phone's own font is used, which is better than no app
  useEffect(() => {
    if (ready) SplashScreen.hide();
  }, [ready]);
  if (!ready) return null;
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <ToastProvider>
          <Screens />
        </ToastProvider>
      </ThemeProvider>
    </QueryClientProvider>
  );
}

function Screens() {
  const { colors, isDark } = useTheme();
  const base = isDark ? DarkTheme : DefaultTheme;
  // The colour behind a screen while it slides in.
  const navigation = { ...base, colors: { ...base.colors, primary: colors.accent, background: colors.paper, card: colors.raised, text: colors.ink, border: colors.line } };
  return (
    <NavigationTheme value={navigation}>
      <StatusBar style="auto" />
      <Stack screenOptions={{ headerShown: false }} />
    </NavigationTheme>
  );
}
