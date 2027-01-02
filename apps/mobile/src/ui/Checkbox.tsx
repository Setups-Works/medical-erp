import { Pressable, StyleSheet, View } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { Icon } from "./Icon";
import { Text } from "./Text";
import { TOUCH } from "./touch";

/** A box to tick. The words belong to it: a tap on them counts too. */
export function Checkbox({ checked, onChange, error, children }: { checked: boolean; onChange: (checked: boolean) => void; error?: string; children: string }) {
  const { colors } = useTheme();
  return (
    <View>
      <Pressable accessibilityRole="checkbox" accessibilityState={{ checked }} accessibilityLabel={children} accessibilityHint={error} onPress={() => onChange(!checked)} style={styles.row}>
        <View style={[styles.box, { backgroundColor: checked ? colors.accent : colors.raised, borderColor: error ? colors.critical : checked ? colors.accent : colors.line3 }]}>{checked ? <Icon name="check" color="paper" size={16} /> : null}</View>
        <Text color="ink2" style={styles.words}>
          {children}
        </Text>
      </Pressable>
      {error ? (
        <Text variant="small" color="critical" accessibilityRole="alert" accessibilityLiveRegion="polite">
          {error}
        </Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", alignItems: "flex-start", gap: 12, minHeight: TOUCH, paddingVertical: 10 },
  box: { width: 22, height: 22, borderRadius: 6, borderWidth: 1, alignItems: "center", justifyContent: "center" },
  words: { flex: 1 },
});
