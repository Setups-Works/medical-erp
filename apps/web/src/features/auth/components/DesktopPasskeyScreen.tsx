"use client";

import { useEffect, useState } from "react";
import { Button, Callout } from "@marunthagam/ui";
import { createCredential, signChallenge, webauthnSupported } from "@/features/platform/webauthn";
import { answerAddress, readQuestion, type DesktopQuestion } from "../desktopPasskey";
import { AuthHeading, AuthShell } from "./AuthShell";

/**
 * /passkey (SEC-13): opened by the desktop app in the computer's browser. The passkey is used here, on the web app's own
 * address, and the answer goes back to the app on this computer. Nothing is sent anywhere else.
 */
export function DesktopPasskeyScreen() {
  const [question, setQuestion] = useState<DesktopQuestion | null | undefined>(undefined);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState(false);
  useEffect(() => setQuestion(readQuestion(window.location.hash)), []);

  const go = async (q: DesktopQuestion) => {
    setBusy(true);
    setFailed(false);
    try {
      const answer = q.kind === "get" ? await signChallenge(q.options as Parameters<typeof signChallenge>[0]) : await createCredential(q.options);
      window.location.replace(answerAddress(q, answer));
    } catch {
      setFailed(true);
      setBusy(false);
    }
  };

  if (question === undefined) return <AuthShell><AuthHeading title="Use your passkey" description="One moment." /></AuthShell>;
  if (question === null)
    return (
      <AuthShell>
        <AuthHeading title="Nothing to confirm" description="Marunthagam on your computer opens this page when it needs your passkey. Go back to the app and try again." />
      </AuthShell>
    );
  return (
    <AuthShell>
      <AuthHeading
        title={question.kind === "get" ? "Confirm it is you" : "Add a passkey"}
        description={question.kind === "get" ? "Marunthagam on this computer needs your passkey to sign in." : "Marunthagam on this computer is adding a passkey for you."}
      />
      <div className="flex flex-col gap-4">
        <Callout tone="info">Continue only if you just asked for this in the Marunthagam app on this computer. If someone sent you this link, close the page.</Callout>
        {!webauthnSupported() && <Callout tone="critical">This browser can&rsquo;t use passkeys. Open the link in another browser.</Callout>}
        {failed && <Callout tone="critical" data-testid="passkey-failed">The passkey didn&rsquo;t answer. Try again.</Callout>}
        <Button size="lg" loading={busy} onClick={() => void go(question)} data-testid="passkey-continue">Use passkey</Button>
        <Button variant="ghost" onClick={() => window.location.replace(answerAddress(question, null))} data-testid="passkey-cancel">Cancel</Button>
      </div>
    </AuthShell>
  );
}
