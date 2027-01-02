import { router } from "expo-router";
import { useState } from "react";
import { useMe } from "@/access/queries";
import { session, useSession } from "@/api/session";
import { problemMessage } from "@/api/problem";
import { PushSection } from "@/features/alerts/PushSection";
import { askBiometrics } from "@/features/auth/biometrics";
import { signOut, useCanUseBiometrics, useSignOutEverywhere } from "@/features/auth/queries";
import { useOutbox } from "@/offline/outbox";
import { unsentWarning } from "@/offline/WaitingSheet";
import { Button, Callout, Card, ConfirmSheet, Header, ListRow, Screen, Section, StatusText, useToast } from "@/ui";

/** Who is signed in on this phone, how it unlocks, and signing out. */
export function AccountScreen() {
  const { person, identifier, biometrics } = useSession();
  const me = useMe();
  const canUse = useCanUseBiometrics();
  const everywhere = useSignOutEverywhere();
  const toast = useToast();
  const { entries, lasting } = useOutbox();
  const unsent = unsentWarning(entries, lasting);
  const connected = me.isSuccess && !me.data.savedAt;
  const offline = me.isError || !!me.data?.savedAt;
  const [asking, setAsking] = useState(false);
  const [leaving, setLeaving] = useState(false);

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

  const signOutEverywhere = () => everywhere.mutate(undefined, { onError: (e) => toast({ text: problemMessage(e, "Couldn't sign out everywhere. Try again."), tone: "critical" }) });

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
      <Section title="Sign out">
        <Button block variant="outline" icon="log-out" title="Sign out" onPress={() => (unsent ? setLeaving(true) : void signOut())} />
        <Button block variant="outline" title="Sign out everywhere" loading={everywhere.isPending} onPress={() => setAsking(true)} />
      </Section>
      <ConfirmSheet open={leaving} onClose={() => setLeaving(false)} title="Sign out now?" description={unsent} action="Sign out" onConfirm={() => void signOut()} />
      <ConfirmSheet
        open={asking}
        onClose={() => setAsking(false)}
        title="Sign out everywhere?"
        description={["You are signed out on every phone, browser and computer, this one too.", unsent].filter(Boolean).join(" ")}
        action="Sign out of all devices"
        onConfirm={signOutEverywhere}
      />
    </Screen>
  );
}
