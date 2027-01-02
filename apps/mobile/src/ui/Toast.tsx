import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import { AccessibilityInfo, StyleSheet, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Button } from "./Button";
import { type Tone, toneOf } from "./Callout";
import { Icon } from "./Icon";
import { Text } from "./Text";

export type ToastMessage = { text: string; tone?: Tone; action?: { title: string; onPress: () => void } };

const ToastContext = createContext<((message: ToastMessage) => void) | null>(null);

/** Something to do, or something that went wrong, needs longer to read. */
const showFor = (m: ToastMessage) => (m.action || m.tone === "critical" || m.tone === "warning" ? 8000 : 4000);

/**
 * `const toast = useToast(); toast({ text: "Bill saved", tone: "success" })`. One at a time: a new one takes the old one's place.
 * For a result only. What the person must decide or correct belongs in the screen, and a toast cannot show over an open Sheet.
 */
export function useToast() {
  const show = useContext(ToastContext);
  if (!show) throw new Error("useToast needs a ToastProvider above it");
  return show;
}

export function ToastProvider({ children }: { children: React.ReactNode }) {
  const { colors, shadowPop } = useTheme();
  const insets = useSafeAreaInsets();
  const [message, setMessage] = useState<ToastMessage | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);

  const show = useCallback((m: ToastMessage) => {
    clearTimeout(timer.current);
    setMessage(m);
    AccessibilityInfo.announceForAccessibility(m.text);
    timer.current = setTimeout(() => setMessage(null), showFor(m));
  }, []);
  useEffect(() => () => clearTimeout(timer.current), []);

  const { icon, color } = toneOf(message?.tone ?? "info");
  const action = message?.action;
  return (
    <ToastContext.Provider value={show}>
      {children}
      {message ? (
        // At the top, so it never covers the total or the main action; touches beside it reach the screen.
        <View pointerEvents="box-none" style={[styles.place, { top: insets.top + 8 }]}>
          <View style={[styles.toast, { backgroundColor: colors.raised, borderColor: colors.line2, boxShadow: shadowPop }]}>
            <Icon name={icon} color={color} />
            <Text variant="label" style={styles.text}>
              {message.text}
            </Text>
            {action ? (
              <Button
                size="sm"
                variant="outline"
                title={action.title}
                onPress={() => {
                  clearTimeout(timer.current);
                  setMessage(null);
                  action.onPress();
                }}
              />
            ) : null}
          </View>
        </View>
      ) : null}
    </ToastContext.Provider>
  );
}

const styles = StyleSheet.create({
  place: { position: "absolute", left: 16, right: 16, alignItems: "center" },
  toast: { flexDirection: "row", alignItems: "center", gap: 10, maxWidth: 480, minHeight: 48, borderWidth: 1, borderRadius: radii.card, paddingHorizontal: 14, paddingVertical: 8 },
  text: { flexShrink: 1 },
});
