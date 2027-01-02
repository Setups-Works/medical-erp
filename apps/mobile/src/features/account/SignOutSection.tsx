import { useState } from "react";
import { problemMessage } from "@/api/problem";
import { signOut, useSignOutEverywhere } from "@/features/auth/queries";
import { useOutbox } from "@/offline/outbox";
import { unsentWarning } from "@/offline/WaitingSheet";
import { Button, ConfirmSheet, useToast } from "@/ui";

/** Sign out of this phone, or of every phone, browser and computer. Work that was not sent is named first. */
export function SignOutSection() {
  const everywhere = useSignOutEverywhere();
  const toast = useToast();
  const { entries, lasting } = useOutbox();
  const unsent = unsentWarning(entries, lasting);
  const [asking, setAsking] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const signOutEverywhere = () => everywhere.mutate(undefined, { onError: (e) => toast({ text: problemMessage(e, "Couldn't sign out everywhere. Try again."), tone: "critical" }) });
  return (
    <>
      <Button block variant="outline" icon="log-out" title="Sign out" onPress={() => (unsent ? setLeaving(true) : void signOut())} />
      <Button block variant="outline" title="Sign out everywhere" loading={everywhere.isPending} onPress={() => setAsking(true)} />
      <ConfirmSheet open={leaving} onClose={() => setLeaving(false)} title="Sign out now?" description={unsent} action="Sign out" onConfirm={() => void signOut()} />
      <ConfirmSheet
        open={asking}
        onClose={() => setAsking(false)}
        title="Sign out everywhere?"
        description={["You are signed out on every phone, browser and computer, this one too.", unsent].filter(Boolean).join(" ")}
        action="Sign out of all devices"
        onConfirm={signOutEverywhere}
      />
    </>
  );
}
