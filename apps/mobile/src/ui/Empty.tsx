import { StyleSheet, View } from "react-native";
import { Text } from "./Text";

/** Nothing to show: one quiet line, and what to do next. */
export function Empty({ title, action }: { title: string; /** A <Button>. */ action?: React.ReactNode }) {
  return (
    <View style={styles.box}>
      <Text color="ink3" style={styles.text}>
        {title}
      </Text>
      {action}
    </View>
  );
}

const styles = StyleSheet.create({
  box: { alignItems: "center", gap: 12, paddingVertical: 40, paddingHorizontal: 16 },
  text: { textAlign: "center" },
});
