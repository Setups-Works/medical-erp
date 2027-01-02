import { StyleSheet, View } from "react-native";
import { type ColorName, type Tint, useTheme } from "@/theme/ThemeProvider";
import { Text } from "./Text";

const TONE: Record<Tint, ColorName> = { green: "success", amber: "warning", red: "critical", slate: "ink4", blue: "ink3", violet: "ink3", pink: "ink3" };

/** A document's status as a dot and a word. The word carries the meaning, the colour only repeats it. */
export function StatusText({ tint = "blue", children }: { tint?: Tint; children: string }) {
  const { colors } = useTheme();
  return (
    <View style={styles.row}>
      <View style={[styles.dot, { backgroundColor: colors[TONE[tint]] }]} />
      <Text variant="small" color={TONE[tint]} style={styles.text}>
        {children}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", alignItems: "center", gap: 6 },
  dot: { width: 6, height: 6, borderRadius: 3 },
  text: { flexShrink: 1 },
});
