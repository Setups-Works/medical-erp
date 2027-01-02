import { translate } from "@marunthagam/ui/i18n";
import { Pressable, StyleSheet, View, useWindowDimensions } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Text } from "./Text";
import { LARGE_TEXT, TOUCH } from "./touch";

/** Choose one of a few: a grey track with a raised active part. */
export function Segmented<T extends string>({ value, onValueChange, options, label }: { value: T; onValueChange: (value: T) => void; options: readonly { value: T; label: string; count?: number }[]; /** What is being chosen, for screen readers. */ label: string }) {
  const { colors } = useTheme();
  const large = useWindowDimensions().fontScale >= LARGE_TEXT;
  return (
    <View accessibilityRole="radiogroup" accessibilityLabel={label} style={[styles.track, { backgroundColor: colors.sunken }]}>
      {options.map((o) => {
        const on = o.value === value;
        return (
          <Pressable
            key={o.value}
            accessibilityRole="radio"
            accessibilityState={{ checked: on }}
            accessibilityLabel={o.count === undefined ? o.label : `${translate(o.label)}, ${o.count}`}
            onPress={() => onValueChange(o.value)}
            style={[styles.part, large && styles.partLarge, { borderColor: on ? colors.line : colors.sunken, backgroundColor: on ? colors.raised : undefined }]}
          >
            <Text variant={on ? "label" : "small"} color={on ? "ink" : "ink3"} style={styles.text}>
              {o.label}
              {o.count === undefined ? "" : ` ${o.count}`}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  track: { flexDirection: "row", flexWrap: "wrap", gap: 2, padding: 3, borderRadius: radii.ctl },
  part: { flex: 1, minHeight: TOUCH, alignItems: "center", justifyContent: "center", borderRadius: radii.tab, borderWidth: 1, paddingHorizontal: 4, paddingVertical: 4 },
  // Two to a line, so words stay whole.
  partLarge: { flexBasis: "40%" },
  text: { textAlign: "center" },
});
