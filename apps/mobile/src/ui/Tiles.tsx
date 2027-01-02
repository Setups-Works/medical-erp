import { Pressable, StyleSheet, View, useWindowDimensions } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Icon, type IconName } from "./Icon";
import { Text } from "./Text";
import { LARGE_TEXT, TOUCH } from "./touch";

export type Tile = { label: string; icon: IconName; onPress: () => void };

/** Shortcuts side by side, for what a person does all day. Below each other with large text, and one alone is a single line. */
export function Tiles({ tiles }: { tiles: readonly Tile[] }) {
  const { colors } = useTheme();
  const { fontScale } = useWindowDimensions();
  const stacked = fontScale >= LARGE_TEXT || tiles.length === 1;
  return (
    <View style={[styles.row, stacked && styles.stacked]}>
      {tiles.map((t) => (
        <Pressable
          key={t.label}
          accessibilityRole="button"
          accessibilityLabel={t.label}
          onPress={t.onPress}
          style={({ pressed }) => [styles.tile, stacked ? styles.wide : styles.tall, { backgroundColor: pressed ? colors.press : colors.raised, borderColor: colors.line }]}
        >
          <Icon name={t.icon} color="accent" size={20} />
          <Text variant="label" style={styles.words}>
            {t.label}
          </Text>
        </Pressable>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", gap: 12 },
  stacked: { flexDirection: "column" },
  tile: { minHeight: TOUCH, alignItems: "center", gap: 8, borderWidth: 1, borderRadius: radii.card, paddingHorizontal: 8, paddingVertical: 14 },
  tall: { flex: 1 },
  wide: { flexDirection: "row", justifyContent: "center", paddingHorizontal: 16 },
  words: { textAlign: "center", flexShrink: 1 },
});
