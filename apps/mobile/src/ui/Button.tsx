import { ActivityIndicator, Pressable, StyleSheet, type PressableProps } from "react-native";
import { type ColorName, useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Icon, type IconName } from "./Icon";
import { Text } from "./Text";
import { TOUCH } from "./touch";

type Variant = "default" | "outline" | "ghost" | "destructive";
type Common = Omit<PressableProps, "children" | "style" | "accessibilityLabel"> & {
  /** `default` is the one primary action of a screen. */
  variant?: Variant;
  loading?: boolean;
  /** Fills the width of its container: the main action at the foot of a screen. */
  block?: boolean;
};
export type ButtonProps = Common &
  ({ title: string; icon?: IconName; size?: "sm" | "md" | "lg"; label?: string } | { title?: undefined; icon: IconName; size?: "icon"; /** What a screen reader says: an icon has no words. */ label: string });

const TEXT: Record<Variant, ColorName> = { default: "paper", destructive: "paper", outline: "ink2", ghost: "ink2" };

export function Button({ variant = "default", size, loading = false, block, title, icon, label, disabled, ...props }: ButtonProps) {
  const { colors } = useTheme();
  const off = disabled || loading;
  const color = TEXT[variant];
  const solid = variant === "default" ? colors.accent : variant === "destructive" ? colors.critical : undefined;
  const small = size === "sm";
  return (
    <Pressable
      {...props}
      accessibilityRole="button"
      accessibilityLabel={label ?? title}
      accessibilityState={{ disabled: !!off, busy: loading }}
      disabled={off}
      // The small button looks 36 high and still answers to a 44 high touch.
      hitSlop={small ? (TOUCH - SMALL) / 2 : undefined}
      style={({ pressed }) => [
        styles.base,
        small ? styles.sm : size === "lg" ? styles.lg : styles.md,
        title === undefined && styles.icon,
        block && styles.block,
        { backgroundColor: solid ?? (variant === "outline" ? colors.raised : undefined) },
        variant === "outline" && { borderWidth: 1, borderColor: colors.line2 },
        pressed && (solid ? styles.pressed : { backgroundColor: colors.press }),
        off && styles.off,
      ]}
    >
      {loading ? <ActivityIndicator size="small" color={colors[color]} /> : icon ? <Icon name={icon} color={color} /> : null}
      {title === undefined ? null : (
        <Text variant={small ? "label" : "strong"} color={color} style={styles.title}>
          {title}
        </Text>
      )}
    </Pressable>
  );
}

const SMALL = 36;
const styles = StyleSheet.create({
  base: { flexDirection: "row", alignItems: "center", justifyContent: "center", gap: 8, borderRadius: radii.ctl, paddingVertical: 6 },
  sm: { minHeight: SMALL, paddingHorizontal: 12 },
  md: { minHeight: TOUCH, paddingHorizontal: 16 },
  lg: { minHeight: 48, paddingHorizontal: 16 },
  icon: { width: TOUCH, paddingHorizontal: 0 },
  block: { alignSelf: "stretch" },
  title: { flexShrink: 1, textAlign: "center" },
  pressed: { opacity: 0.85 },
  off: { opacity: 0.5 },
});
