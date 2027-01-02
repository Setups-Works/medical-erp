import { StyleSheet, View } from "react-native";
import { Text } from "./Text";

/** A small heading above a card or list, with room for a word or a button on the right. */
export function Section({ title, right, children }: { title: string; right?: React.ReactNode; children: React.ReactNode }) {
  return (
    <View style={styles.section}>
      <View style={styles.head}>
        <Text variant="strong" accessibilityRole="header" style={styles.title}>
          {title}
        </Text>
        {typeof right === "string" ? (
          <Text variant="small" color="ink3">
            {right}
          </Text>
        ) : (
          right
        )}
      </View>
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  section: { gap: 12 },
  head: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", gap: 12, marginTop: 4 },
  title: { flexShrink: 1 },
});
