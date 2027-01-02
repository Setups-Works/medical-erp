import { router } from "expo-router";
import { StyleSheet, View } from "react-native";
import { useSession } from "@/api/session";
import { env } from "@/config/env";
import { Button, Callout, Screen, Text, Wordmark } from "@/ui";
import { SignInForm } from "./SignInForm";

/** One sign-in for every role: the account decides what opens next. */
export function LoginScreen() {
  const { notice } = useSession();
  return (
    <Screen>
      <View style={styles.middle}>
        <View style={styles.brand}>
          <Wordmark />
          <Text color="ink3">Your pharmacy, in your pocket.</Text>
        </View>
        {env.apiUrl ? null : (
          <Callout tone="warning" title="No server address">
            Set EXPO_PUBLIC_API_URL in apps/mobile/.env.local, then start again.
          </Callout>
        )}
        {notice ? <Callout>{notice}</Callout> : null}
        <SignInForm action="Sign in" />
        {__DEV__ ? <Button variant="ghost" title="Open the design kit" onPress={() => router.push("/kit")} /> : null}
        <Text variant="small" color="ink3" style={styles.build}>
          {env.appName} · Version {env.version}
        </Text>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  middle: { flex: 1, justifyContent: "center", gap: 16, paddingVertical: 24 },
  brand: { gap: 2, marginBottom: 8 },
  build: { textAlign: "center" },
});
