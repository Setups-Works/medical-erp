import { StyleSheet, View } from "react-native";
import { Button } from "./Button";
import { Text } from "./Text";

/** The top of a screen. With `onBack` it is a screen below another one, with a smaller title. */
export function Header({ title, sub, onBack, right }: { title: string; sub?: string; onBack?: () => void; right?: React.ReactNode }) {
  return (
    <View style={styles.header}>
      {onBack ? (
        <View style={styles.back}>
          <Button variant="ghost" icon="arrow-left" label="Back" onPress={onBack} />
        </View>
      ) : null}
      <View style={styles.words}>
        <Text variant={onBack ? "heading" : "title"} accessibilityRole="header">
          {title}
        </Text>
        {sub ? (
          <Text variant="small" color="ink3">
            {sub}
          </Text>
        ) : null}
      </View>
      {right}
    </View>
  );
}

const styles = StyleSheet.create({
  header: { flexDirection: "row", alignItems: "center", gap: 8, paddingHorizontal: 16, paddingTop: 8, paddingBottom: 12 },
  back: { marginLeft: -12 },
  words: { flex: 1 },
});
