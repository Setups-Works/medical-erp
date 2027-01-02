import { router } from "expo-router";
import { useMe } from "@/access/queries";
import { session, useSession } from "@/api/session";
import { problemMessage } from "@/api/problem";
import { PushSection } from "@/features/alerts/PushSection";
import { askBiometrics } from "@/features/auth/biometrics";
import { useCanUseBiometrics } from "@/features/auth/queries";
import { Button, Callout, Card, Header, ListRow, Screen, Section, StatusText, useToast } from "@/ui";

/** Who is signed in on this phone, how it unlocks, and its notifications. */
export function AccountScreen() {
  const { person, identifier, biometrics } = useSession();
  const me = useMe();
  const canUse = useCanUseBiometrics();
  const toast = useToast();
  const connected = me.isSuccess && !me.data.savedAt;
  const offline = me.isError || !!me.data?.savedAt;

  const toggle = async () => {
    if (biometrics) {
      session.setBiometrics(false);
      toast({ text: "The app no longer asks for fingerprint or face." });
    } else if (await askBiometrics()) {
      session.setBiometrics(true);
      toast({ text: "Fingerprint or face unlock is on.", tone: "success" });
    } else {
      toast({ text: "Couldn't turn it on. Try again.", tone: "warning" });
    }
  };

  return (
    <Screen aboveBar header={<Header title="My account" onBack={() => router.navigate("/more")} />} onRefresh={me.refetch}>
      <Card list>
        <ListRow icon="user" title={person?.fullName || identifier} sub={person?.email || identifier} right={<StatusText tint={connected ? "green" : offline ? "amber" : "blue"}>{connected ? "Signed in" : offline ? "Not connected" : "Connecting"}</StatusText>} />
      </Card>
      {me.isError ? <Callout tone="warning">{problemMessage(me.error, "Couldn't reach the server. Pull down to try again.")}</Callout> : null}
      <Section title="Unlock">
        {canUse.data || biometrics ? (
          <Button block variant="outline" icon="fingerprint" title={biometrics ? "Turn off fingerprint or face" : "Unlock with fingerprint or face"} onPress={() => void toggle()} />
        ) : (
          <Callout>To unlock with fingerprint or face, set it up in this phone’s settings first.</Callout>
        )}
      </Section>
      <PushSection />
    </Screen>
  );
}
