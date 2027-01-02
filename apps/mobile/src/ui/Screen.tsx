import { useState } from "react";
import { KeyboardAvoidingView, Platform, RefreshControl, ScrollView, StyleSheet, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useTheme } from "@/theme/ThemeProvider";

type Props = {
  header?: React.ReactNode;
  children: React.ReactNode;
  /** Stays at the bottom, above the keyboard: the total and the main action. */
  footer?: React.ReactNode;
  /** false when the content scrolls by itself, such as a FlatList. */
  scroll?: boolean;
  /** true on a screen with the bottom bar, which keeps clear of the phone's edge itself. */
  aboveBar?: boolean;
  /** Pulling down. The wheel turns until it is done, and never for a refresh nobody asked for. */
  onRefresh?: () => Promise<unknown>;
};

/** Every screen starts with this: paper background, clear of the notch, and nothing hidden by the keyboard. */
export function Screen({ header, children, footer, scroll = true, aboveBar = false, onRefresh }: Props) {
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const [refreshing, setRefreshing] = useState(false);
  const pull = () => {
    setRefreshing(true);
    void onRefresh?.()
      .catch(() => undefined) // The screen shows what went wrong.
      .finally(() => setRefreshing(false));
  };
  const edge = aboveBar ? 0 : insets.bottom;
  const sides = { paddingLeft: insets.left, paddingRight: insets.right };
  return (
    <KeyboardAvoidingView behavior={Platform.OS === "ios" ? "padding" : undefined} style={[styles.fill, sides, { backgroundColor: colors.paper, paddingTop: insets.top }]}>
      {header}
      {scroll ? (
        <ScrollView
          style={styles.fill}
          contentContainerStyle={[styles.content, { paddingBottom: 16 + (footer ? 0 : edge) }]}
          keyboardShouldPersistTaps="handled"
          refreshControl={onRefresh ? <RefreshControl refreshing={refreshing} onRefresh={pull} tintColor={colors.ink3} colors={[colors.accent]} progressBackgroundColor={colors.raised} /> : undefined}
        >
          {children}
        </ScrollView>
      ) : (
        <View style={styles.fill}>{children}</View>
      )}
      {footer ? <View style={[styles.footer, { backgroundColor: colors.raised, borderColor: colors.line, paddingBottom: Math.max(12, edge) }]}>{footer}</View> : null}
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  content: { flexGrow: 1, gap: 12, paddingHorizontal: 16 },
  footer: { borderTopWidth: 1, gap: 10, paddingHorizontal: 16, paddingTop: 12 },
});
