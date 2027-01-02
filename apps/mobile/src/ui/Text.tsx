import { Text as NativeText, StyleSheet, type TextProps as NativeTextProps } from "react-native";
import { formatMoney } from "@marunthagam/ui/format";
import { type ColorName, useTheme } from "@/theme/ThemeProvider";
import { fonts } from "@/theme/fonts";

const styles = StyleSheet.create({
  title: { fontFamily: fonts.semibold, fontSize: 24, lineHeight: 29, letterSpacing: -0.53 },
  heading: { fontFamily: fonts.semibold, fontSize: 18, lineHeight: 23, letterSpacing: -0.4 },
  strong: { fontFamily: fonts.medium, fontSize: 14, lineHeight: 20 },
  body: { fontFamily: fonts.regular, fontSize: 14, lineHeight: 20 },
  label: { fontFamily: fonts.medium, fontSize: 13, lineHeight: 18 },
  small: { fontFamily: fonts.regular, fontSize: 12.5, lineHeight: 17 },
  code: { fontFamily: fonts.mono, fontSize: 13.5, lineHeight: 19 },
  total: { fontFamily: fonts.monoSemibold, fontSize: 24, lineHeight: 30, letterSpacing: -0.5 },
  wordmark: { fontFamily: fonts.brand, fontSize: 48, lineHeight: 54, letterSpacing: -0.48 },
  tabular: { fontVariant: ["tabular-nums"] },
});

export type TextProps = NativeTextProps & { variant?: Exclude<keyof typeof styles, "tabular" | "wordmark">; color?: ColorName; tabular?: boolean };

/** All text in the app. Sizes follow the phone's text size, so never give a row with text a fixed height. */
export function Text({ variant = "body", color = "ink", tabular, style, ...props }: TextProps) {
  const { colors } = useTheme();
  return <NativeText {...props} style={[styles[variant], { color: colors[color] }, (tabular || variant === "code" || variant === "total") && styles.tabular, style]} />;
}

/** Money from the API, as a string and never a number: ₹1,23,456.50. `total` is the one big figure of a screen. */
export function Amount({ value, total, ...props }: Omit<TextProps, "children" | "variant"> & { value: string | null | undefined; total?: boolean }) {
  return (
    // A big total shrinks to fit: a number broken over two lines is read wrong.
    <Text variant={total ? "total" : "code"} numberOfLines={total ? 1 : undefined} adjustsFontSizeToFit={total} {...props}>
      {formatMoney(value)}
    </Text>
  );
}

/** The only place Instrument Serif is used. */
export function Wordmark() {
  const { colors } = useTheme();
  return (
    <NativeText accessibilityRole="header" numberOfLines={1} adjustsFontSizeToFit style={[styles.wordmark, { color: colors.ink }]}>
      Marunthagam
    </NativeText>
  );
}
