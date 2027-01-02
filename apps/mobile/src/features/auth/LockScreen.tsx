import { useCallback, useEffect, useRef, useState } from "react";
import { BackHandler, StyleSheet, View } from "react-native";
import { api } from "@/api/client";
import { session, useSession } from "@/api/session";
import { Button, Callout, ConfirmSheet, Screen, Text, Wordmark } from "@/ui";
import { askBiometrics } from "./biometrics";
import { useOutbox } from "@/offline/outbox";
import { unsentWarning } from "@/offline/WaitingSheet";
import { signOut } from "./queries";
import { SignInForm } from "./SignInForm";

/** Covers the app without leaving the screen below, so a bill being made is still there. Fingerprint or face if the person chose it, else the password. */
export function LockScreen() {
  const { person, identifier, biometrics } = useSession();
  const { entries, lasting } = useOutbox();
  const [failed, setFailed] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const asked = useRef(false);

  const ask = useCallback(async () => {
    setFailed(false);
    if (!(await askBiometrics())) return setFailed(true);
    session.unlock();
    void api.refresh(); // The server may say the session has ended; without a connection the app still opens.
  }, []);

  useEffect(() => {
    if (!biometrics || asked.current) return;
    asked.current = true;
    void ask();
  }, [biometrics, ask]);

  // Android's back button must not reach the screen below.
  useEffect(() => {
    const back = BackHandler.addEventListener("hardwareBackPress", () => {
      BackHandler.exitApp();
      return true;
    });
    return () => back.remove();
  }, []);

  return (
    <View style={StyleSheet.absoluteFill} accessibilityViewIsModal testID="lock-screen">
      <Screen>
        <View style={styles.middle}>
          <View style={styles.brand}>
            <Wordmark />
            <Text color="ink3">Locked. Signed in as {person?.fullName || identifier}.</Text>
          </View>
          {failed ? <Callout tone="warning">That didn’t work. Try again, or use your password.</Callout> : null}
          <SignInForm identifier={identifier} email={person?.email} action="Unlock" />
          {biometrics ? <Button size="lg" block variant="outline" icon="fingerprint" title="Use fingerprint or face" onPress={() => void ask()} /> : null}
          <Button variant="ghost" title="Sign in as someone else" onPress={() => setLeaving(true)} />
        </View>
        <ConfirmSheet open={leaving} onClose={() => setLeaving(false)} title="Sign out of this phone?" description={["Your email or mobile and password are needed to sign in again.", unsentWarning(entries, lasting)].filter(Boolean).join(" ")} action="Sign out" onConfirm={() => void signOut()} />
      </Screen>
    </View>
  );
}

const styles = StyleSheet.create({
  middle: { flex: 1, gap: 16, paddingTop: 48, paddingBottom: 24 },
  brand: { gap: 2, marginBottom: 24 },
});
