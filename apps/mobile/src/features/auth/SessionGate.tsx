import { useEffect } from "react";
import { AppState, StyleSheet, View } from "react-native";
import { api } from "@/api/client";
import { session, useSession } from "@/api/session";
import { CoverSheets } from "@/ui";
import { LockScreen } from "./LockScreen";

const CHECK_EVERY_MS = 10_000;

/** Around every screen: notes each touch, locks after the business's idle time, and covers the app while it is locked. */
export function SessionGate({ children }: { children: React.ReactNode }) {
  const locked = useSession().status === "locked";

  useEffect(() => {
    const timer = setInterval(() => session.checkIdle(), CHECK_EVERY_MS);
    const app = AppState.addEventListener("change", (next) => (next === "active" ? session.checkIdle() : session.rest()));
    return () => {
      clearInterval(timer);
      app.remove();
    };
  }, []);

  const touched = () => {
    if (session.touched()) void api.refresh();
    return false; // Only looks; the touch goes on to the screen.
  };

  return (
    <View style={styles.fill} onStartShouldSetResponderCapture={touched}>
      <CoverSheets value={locked}>
        <View style={styles.fill} importantForAccessibility={locked ? "no-hide-descendants" : "auto"} accessibilityElementsHidden={locked}>
          {children}
        </View>
      </CoverSheets>
      {locked ? <LockScreen /> : null}
    </View>
  );
}

const styles = StyleSheet.create({ fill: { flex: 1 } });
