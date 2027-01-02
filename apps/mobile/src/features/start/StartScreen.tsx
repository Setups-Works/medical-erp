import { useTheme } from "expo-router";
import { Pressable, ScrollView, StyleSheet, Text } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { env } from "@/config/env";
import { useServerCheck } from "./queries";

/** First screen of the app shell: says which build this is and whether it reaches the server. Sign-in (MF-03) takes its place. */
export function StartScreen() {
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const check = useServerCheck();
  const text = { color: colors.text };

  const status = !env.apiUrl
    ? "No server address. Set EXPO_PUBLIC_API_URL in apps/mobile/.env.local, then start again."
    : check.isFetching
      ? "Connecting to the server…"
      : check.isSuccess
        ? "Connected to the server."
        : "Couldn’t reach the server. Check your internet connection, then try again.";

  return (
    <ScrollView
      style={{ backgroundColor: colors.background }}
      contentContainerStyle={[styles.page, { paddingTop: insets.top + 24, paddingBottom: insets.bottom + 24 }]}
    >
      <Text accessibilityRole="header" style={[styles.title, text]}>
        {env.appName}
      </Text>
      <Text accessibilityLiveRegion="polite" style={[styles.body, text]}>
        {status}
      </Text>
      {check.isError && !check.isFetching ? (
        <Pressable accessibilityRole="button" onPress={() => void check.refetch()} style={[styles.button, { borderColor: colors.border }]}>
          <Text style={[styles.body, text]}>Try again</Text>
        </Pressable>
      ) : null}
      <Text style={[styles.small, text]}>Version {env.version}</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { flexGrow: 1, justifyContent: "center", paddingHorizontal: 24, gap: 16 },
  title: { fontSize: 28, fontWeight: "600" },
  body: { fontSize: 16, lineHeight: 24 },
  small: { fontSize: 13 },
  button: { alignSelf: "flex-start", minHeight: 44, justifyContent: "center", paddingHorizontal: 16, borderWidth: 1, borderRadius: 8 },
});
