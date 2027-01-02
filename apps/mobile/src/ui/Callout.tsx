import { StyleSheet, View } from "react-native";
import { type ColorName, useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Icon, type IconName } from "./Icon";
import { Text } from "./Text";

const TONES = {
  info: { icon: "info", color: "data" },
  success: { icon: "check-circle", color: "success" },
  warning: { icon: "alert", color: "warning" },
  critical: { icon: "x-circle", color: "critical" },
} as const satisfies Record<string, { icon: IconName; color: ColorName }>;
export type Tone = keyof typeof TONES;
export const toneOf = (tone: Tone) => TONES[tone];

/** A message inside the screen. It always has an icon and words, never colour alone. */
export function Callout({ tone = "info", title, children }: { tone?: Tone; title?: string; children?: string }) {
  const { colors } = useTheme();
  const { icon, color } = TONES[tone];
  return (
    <View accessible accessibilityRole={tone === "critical" ? "alert" : undefined} style={[styles.box, { backgroundColor: colors.side, borderColor: colors.line }]}>
      <Icon name={icon} color={color} />
      <View style={styles.words}>
        {title ? <Text variant="label">{title}</Text> : null}
        {children ? (
          <Text variant="small" color="ink2">
            {children}
          </Text>
        ) : null}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  box: { flexDirection: "row", gap: 10, borderWidth: 1, borderRadius: radii.tile, paddingHorizontal: 12, paddingVertical: 10 },
  words: { flex: 1, gap: 1 },
});
