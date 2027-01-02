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
        <Button size="lg" block variant="outline" icon="store" title="Create a new shop" onPress={() => router.push("/signup")} />
        <View style={styles.space} />
        <Callout tone="success" title="Works without internet">
          Only the first sign-in needs a connection. After that the app opens without one.
        </Callout>
        {__DEV__ ? <Button variant="ghost" title="Open the design kit" onPress={() => router.push("/kit")} /> : null}
        <Text variant="small" color="ink3" style={styles.build}>
          {env.appName} · Version {env.version}
        </Text>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  middle: { flex: 1, gap: 16, paddingTop: 48, paddingBottom: 8 },
  brand: { gap: 2, marginBottom: 24 },
  space: { flexGrow: 1 },
  build: { textAlign: "center" },
});
