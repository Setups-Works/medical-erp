import { Linking } from "react-native";
import { problemMessage } from "@/api/problem";
import { canPush } from "@/devices/push";
import { Button, Callout, Section, useToast } from "@/ui";
import { usePush, useTurnOffPush, useTurnOnPush } from "./push";

/** In My account: pushes on this phone. */
export function PushSection() {
  const push = usePush();
  const on = useTurnOnPush();
  const off = useTurnOffPush();
  const toast = useToast();
  const failed = (text: string) => (e: unknown) => toast({ text: problemMessage(e, text), tone: "critical" });
  const turnOn = () =>
    on.mutate(undefined, {
      onSuccess: (now) => now === "on" && toast({ text: "Notifications are on.", tone: "success" }),
      onError: failed("Couldn't turn on notifications. Try again."),
    });
  const turnOff = () => off.mutate(undefined, { onSuccess: () => toast({ text: "Notifications are off on this phone." }), onError: failed("Couldn't turn off notifications. Try again.") });

  const body = () => {
    if (!canPush()) return <Callout>This version of the app can’t notify you while it is closed.</Callout>;
    if (push.isError) return <Callout tone="warning">{problemMessage(push.error, "Couldn't check notifications. Pull down to try again.")}</Callout>;
    switch (push.data) {
      case undefined:
        return <Button block variant="outline" title="Turn on notifications" disabled />;
      case "unavailable":
        return <Callout>Notifications while the app is closed are not available yet.</Callout>;
      case "on":
        return <Button block variant="outline" title="Turn off notifications" loading={off.isPending} onPress={turnOff} />;
      case "blocked":
        return (
          <>
            <Callout tone="warning">Your phone doesn’t allow notifications from Marunthagam. Allow them in the phone’s settings.</Callout>
            <Button block variant="outline" title="Open settings" onPress={() => void Linking.openSettings()} />
          </>
        );
      default:
        return <Button block variant="outline" title="Turn on notifications" loading={on.isPending} onPress={turnOn} />;
    }
  };
  return <Section title="Notifications">{body()}</Section>;
}
