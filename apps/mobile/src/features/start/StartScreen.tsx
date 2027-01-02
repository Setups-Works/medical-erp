import { router } from "expo-router";
import { StyleSheet, View } from "react-native";
import { env } from "@/config/env";
import { Button, Callout, Screen, Text, Wordmark } from "@/ui";
import { useServerCheck } from "./queries";

/** First screen of the app shell: says which build this is and whether it reaches the server. Sign-in (MF-03) takes its place. */
export function StartScreen() {
  const check = useServerCheck();
  return (
    <Screen>
      <View style={styles.middle}>
        <Wordmark />
        {!env.apiUrl ? (
          <Callout tone="warning" title="No server address">
            Set EXPO_PUBLIC_API_URL in apps/mobile/.env.local, then start again.
          </Callout>
        ) : check.isFetching ? (
          <Callout>Connecting to the server…</Callout>
        ) : check.isSuccess ? (
          <Callout tone="success">Connected to the server.</Callout>
        ) : (
          <>
            <Callout tone="critical" title="Couldn’t reach the server">
              Check your internet connection, then try again.
            </Callout>
            <Button variant="outline" title="Try again" onPress={() => void check.refetch()} />
          </>
        )}
        {__DEV__ ? <Button variant="outline" title="Open the design kit" onPress={() => router.push("/kit")} /> : null}
        <Text variant="small" color="ink3">
          {env.appName} · Version {env.version}
        </Text>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({ middle: { flex: 1, justifyContent: "center", gap: 16 } });
