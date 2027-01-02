import { Button, Card, Text, useToast } from "@/ui";
import { problemMessage } from "@/api/problem";
import { StyleSheet, View } from "react-native";
import { useLaterPush, usePush, useTurnOnPush } from "./push";

/** Once on Home: says what it is for before the phone asks its own question. */
export function PushOffer() {
  const push = usePush();
  const on = useTurnOnPush();
  const later = useLaterPush();
  const toast = useToast();
  if (push.data !== "new") return null;
  const turnOn = () =>
    on.mutate(undefined, {
      onSuccess: (now) => toast(now === "on" ? { text: "Notifications are on.", tone: "success" } : { text: "Your phone doesn't allow notifications. You can change that in My account.", tone: "warning" }),
      onError: (e) => toast({ text: problemMessage(e, "Couldn't turn on notifications. Try again."), tone: "critical" }),
    });
  return (
    <Card>
      <View style={styles.box}>
        <Text variant="label">Hear about approvals and alerts when the app is closed</Text>
        <Text variant="small" color="ink2">
          A notification says only what waits. It never shows a name or an amount.
        </Text>
        <Button block title="Turn on notifications" loading={on.isPending} onPress={turnOn} />
        <Button block variant="outline" title="Not now" onPress={() => later.mutate()} />
      </View>
    </Card>
  );
}

const styles = StyleSheet.create({ box: { gap: 10 } });
