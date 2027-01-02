import { StyleSheet, View } from "react-native";
import { barHeights } from "@marunthagam/ui/figures";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Text } from "./Text";

const TALLEST = 72;

/** One bar for each day, the last one (today) in the accent. `value` is the API's amount; `said` is how a screen reader says it. */
export function DayBars({ label, days }: { label: string; days: readonly { day: string; value: string; said: string }[] }) {
  const { colors } = useTheme();
  const heights = barHeights(days.map((d) => d.value));
  return (
    <View accessible accessibilityRole="image" accessibilityLabel={`${label}: ${days.map((d) => `${d.day} ${d.said}`).join(", ")}`} style={styles.row}>
      {days.map((d, i) => {
        const last = i === days.length - 1;
        return (
          <View key={i} style={styles.day}>
            <View style={styles.space}>
              <View style={[styles.bar, { height: Math.max(2, (heights[i]! / 100) * TALLEST), backgroundColor: last ? colors.accent : colors.accentLine }]} />
            </View>
            <Text variant="small" color={last ? "ink" : "ink3"} numberOfLines={1} adjustsFontSizeToFit style={styles.name}>
              {d.day}
            </Text>
          </View>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", gap: 8 },
  day: { flex: 1, gap: 4 },
  space: { height: TALLEST, justifyContent: "flex-end" },
  bar: { borderRadius: radii.xs },
  name: { textAlign: "center" },
});
