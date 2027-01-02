import { StyleSheet, View } from "react-native";
import { type Tint, useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Text } from "./Text";

/** A short tag: schedule H, low stock, draft. Which tint means what: DESIGN_LANGUAGE.md, "Status colours". */
export function Badge({ tint = "slate", children }: { tint?: Tint; children: string }) {
  const { tints } = useTheme();
  const t = tints[tint];
  return (
    <View style={[styles.badge, { backgroundColor: t.background, borderColor: t.line }]}>
      <Text variant="label" style={[styles.text, { color: t.text }]}>
        {children}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  badge: { alignSelf: "flex-start", borderRadius: radii.xs, borderWidth: 1, paddingHorizontal: 6 },
  text: { fontSize: 11.5, lineHeight: 17 },
});
