import { createContext, useContext } from "react";
import { KeyboardAvoidingView, Modal, Platform, Pressable, ScrollView, StyleSheet, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Button } from "./Button";
import { Text } from "./Text";

const Covered = createContext(false);
/** Closes every open sheet while the app is locked: the phone draws a sheet above everything else, the lock screen too. */
export const CoverSheets = Covered.Provider;

/** A panel over the bottom of the screen: choose a batch, filter a list, a short form. The cross, a tap outside and Android's back button all close it. */
export function Sheet({ open, onClose, title, description, children, footer }: { open: boolean; onClose: () => void; title: string; description?: string; children: React.ReactNode; footer?: React.ReactNode }) {
  const { colors, shadowPop } = useTheme();
  const insets = useSafeAreaInsets();
  const covered = useContext(Covered);
  return (
    <Modal visible={open && !covered} transparent animationType="fade" statusBarTranslucent navigationBarTranslucent onRequestClose={onClose} supportedOrientations={["portrait", "landscape"]}>
      <KeyboardAvoidingView behavior={Platform.OS === "ios" ? "padding" : "height"} style={styles.fill}>
        {/* Screen readers use the Close button; this is only the area outside. */}
        <Pressable accessible={false} testID="sheet-outside" onPress={onClose} style={[StyleSheet.absoluteFill, { backgroundColor: colors.scrim }]} />
        <View accessibilityViewIsModal style={[styles.panel, { backgroundColor: colors.raised, boxShadow: shadowPop, marginTop: insets.top + 24, paddingBottom: Math.max(16, insets.bottom) }]}>
          <View style={[styles.head, { borderColor: colors.line }]}>
            <View style={styles.words}>
              <Text variant="heading" accessibilityRole="header">
                {title}
              </Text>
              {description ? (
                <Text variant="small" color="ink3">
                  {description}
                </Text>
              ) : null}
            </View>
            <Button variant="ghost" icon="x" label="Close" onPress={onClose} />
          </View>
          <ScrollView style={styles.scroll} contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
            {children}
          </ScrollView>
          {footer ? <View style={styles.footer}>{footer}</View> : null}
        </View>
      </KeyboardAvoidingView>
    </Modal>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1, justifyContent: "flex-end" },
  panel: { flexShrink: 1, borderTopLeftRadius: radii.dlg, borderTopRightRadius: radii.dlg },
  head: { flexDirection: "row", alignItems: "center", gap: 8, paddingLeft: 16, paddingRight: 8, paddingVertical: 10, borderBottomWidth: 1 },
  words: { flex: 1 },
  scroll: { flexGrow: 0 },
  content: { gap: 12, padding: 16 },
  footer: { gap: 10, paddingHorizontal: 16 },
});
