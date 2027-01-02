import { QueryClientProvider } from "@tanstack/react-query";
import { useFonts } from "expo-font";
import { DarkTheme, DefaultTheme, ThemeProvider as NavigationTheme, SplashScreen, Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { useEffect, useState } from "react";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";
import { session, useSession } from "@/api/session";
import { SessionGate } from "@/features/auth/SessionGate";
import { PushTap } from "@/features/alerts/PushTap";
import { startPush } from "@/features/alerts/push";
import { startOffline } from "@/offline/start";
import { CrashBoundary } from "@/crash/CrashBoundary";
import { startCrashReports } from "@/crash/report";
import { LanguageGate } from "@/language/LanguageGate";
import { openLanguage } from "@/language/language";
import { openTheme } from "@/theme/choice";
import { ThemeProvider, useTheme } from "@/theme/ThemeProvider";
import { fontFiles } from "@/theme/fonts";
import { ToastProvider } from "@/ui";

startCrashReports();
void SplashScreen.preventAutoHideAsync();

export default function RootLayout() {
  const [loaded, failed] = useFonts(fontFiles);
  const opening = useSession().status === "opening";
  const [chosen, setChosen] = useState(false);
  useEffect(() => {
    // Light or dark and the language, before anything is drawn.
    void Promise.allSettled([openTheme(), openLanguage()]).then(() => setChosen(true));
  }, []);
  useEffect(startOffline, []);
  useEffect(startPush, []);
  useEffect(() => {
    void session.open().then(() => {
      if (session.get().status === "signedIn") void api.refresh();
    });
  }, []);
  const ready = (loaded || !!failed) && chosen && !opening; // without our fonts the phone's own font is used, which is better than no app
  useEffect(() => {
    if (ready) SplashScreen.hide();
  }, [ready]);
  if (!ready) return null;
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <ToastProvider>
          <CrashBoundary screen="app">
            <Screens />
          </CrashBoundary>
        </ToastProvider>
      </ThemeProvider>
    </QueryClientProvider>
  );
}

function Screens() {
  const { colors, isDark } = useTheme();
  const { status } = useSession();
  const base = isDark ? DarkTheme : DefaultTheme;
  // The colour behind a screen while it slides in.
  const navigation = { ...base, colors: { ...base.colors, primary: colors.accent, background: colors.paper, card: colors.raised, text: colors.ink, border: colors.line } };
  return (
    <NavigationTheme value={navigation}>
      <StatusBar style="auto" />
      <PushTap />
      <SessionGate>
        <LanguageGate>
          <Stack screenOptions={{ headerShown: false }}>
            <Stack.Protected guard={status !== "signedOut"}>
              <Stack.Screen name="(app)" />
            </Stack.Protected>
            <Stack.Protected guard={status === "signedOut"}>
              <Stack.Screen name="(auth)/login" />
              <Stack.Screen name="(auth)/signup" />
            </Stack.Protected>
          </Stack>
        </LanguageGate>
      </SessionGate>
    </NavigationTheme>
  );
}
