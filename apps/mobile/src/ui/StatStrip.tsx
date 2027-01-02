import { translate } from "@marunthagam/ui/i18n";
import { Pressable, StyleSheet, useWindowDimensions } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { Card } from "./Card";
import { Skeleton } from "./Skeleton";
import { Text } from "./Text";
import { LARGE_TEXT, TOUCH } from "./touch";

/** `value` comes formatted. Leave it undefined while it loads. */
export type Stat = { label: string; value: string | undefined; hint?: string; /** Opens what is behind the figure. */ onPress?: () => void };

/** The headline figures of a screen: two across, one card, hairlines between. */
export function StatStrip({ stats }: { stats: readonly Stat[] }) {
  const { colors } = useTheme();
  const across = useWindowDimensions().fontScale >= LARGE_TEXT ? 1 : 2;
  return (
    <Card style={styles.strip}>
      {stats.map((s, i) => {
        const last = i === stats.length - 1;
        return (
          <Pressable
            key={s.label}
            accessible
            accessibilityRole={s.onPress ? "button" : undefined}
            disabled={!s.onPress}
            onPress={s.onPress}
            accessibilityLabel={`${translate(s.label)}: ${s.value ?? "loading"}${s.hint ? `, ${s.hint}` : ""}`}
            style={({ pressed }) => [
              styles.cell,
              { width: across === 1 || (last && i % 2 === 0) ? "100%" : "50%", borderColor: colors.line },
              i >= across && styles.below,
              across === 2 && i % 2 === 1 && styles.beside,
              pressed && { backgroundColor: colors.press },
            ]}
          >
            <Text variant="small" color="ink3">
              {s.label}
            </Text>
            {s.value === undefined ? <Skeleton width={80} height={25} /> : (
              <Text variant="heading" tabular numberOfLines={1} adjustsFontSizeToFit style={styles.value}>
                {s.value}
              </Text>
            )}
            {s.hint ? (
              <Text variant="small" color="ink4">
                {s.hint}
              </Text>
            ) : null}
          </Pressable>
        );
      })}
    </Card>
  );
}

const styles = StyleSheet.create({
  strip: { flexDirection: "row", flexWrap: "wrap", padding: 0, overflow: "hidden" },
  cell: { minHeight: TOUCH, paddingHorizontal: 16, paddingVertical: 12, gap: 3 },
  below: { borderTopWidth: 1 },
  beside: { borderLeftWidth: 1 },
  value: { fontSize: 19, lineHeight: 25 },
});
