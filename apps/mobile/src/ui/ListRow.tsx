import { Pressable, StyleSheet, View, useWindowDimensions } from "react-native";
import { type ColorName, useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Icon, type IconName } from "./Icon";
import { Text } from "./Text";
import { LARGE_TEXT, TOUCH } from "./touch";

type Props = {
  title: string;
  /** An invoice, batch or order number: set in mono. */
  code?: boolean;
  /** Beside the title, such as the badge of a schedule H medicine. */
  badge?: React.ReactNode;
  sub?: string;
  icon?: IconName;
  iconColor?: ColorName;
  /** The right side: an <Amount>, a <StatusText>, or both. */
  right?: React.ReactNode;
  /** One of a choice: said by screen readers. */
  selected?: boolean;
  /** Makes the whole row a button. With nothing on the right it also shows an arrow. */
  onPress?: () => void;
};

/** A row of a `<Card list>`. Long names wrap, and with large text the right side moves below. */
export function ListRow({ title, code, badge, sub, icon, iconColor = "ink2", right, selected, onPress }: Props) {
  const { colors } = useTheme();
  const stacked = useWindowDimensions().fontScale >= LARGE_TEXT;
  return (
    <Pressable
      onPress={onPress}
      disabled={!onPress}
      accessible={!!onPress}
      accessibilityState={selected === undefined ? undefined : { selected }}
      accessibilityRole={onPress ? "button" : undefined}
      style={({ pressed }) => [styles.row, pressed && { backgroundColor: colors.press }]}
    >
      {icon ? (
        <View style={[styles.tile, { backgroundColor: colors.sunken }]}>
          <Icon name={icon} color={iconColor} />
        </View>
      ) : null}
      <View style={[styles.content, stacked && styles.stacked]}>
        <View style={[styles.words, stacked && styles.wordsStacked]}>
          <View style={styles.title}>
            <Text variant={code ? "code" : "strong"} style={styles.shrink}>
              {title}
            </Text>
            {badge}
          </View>
          {sub ? (
            <Text variant="small" color="ink3">
              {sub}
            </Text>
          ) : null}
        </View>
        {right ? <View style={stacked ? undefined : styles.right}>{right}</View> : null}
      </View>
      {onPress && !right ? <Icon name="chevron-right" color="ink4" size={16} /> : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", alignItems: "center", gap: 12, minHeight: TOUCH, paddingHorizontal: 14, paddingVertical: 11 },
  tile: { width: 36, height: 36, borderRadius: radii.tile, alignItems: "center", justifyContent: "center" },
  content: { flex: 1, flexDirection: "row", alignItems: "center", gap: 12 },
  stacked: { flexDirection: "column", alignItems: "flex-start", gap: 4 },
  words: { flex: 1, gap: 1 },
  wordsStacked: { flex: 0, alignSelf: "stretch" },
  title: { flexDirection: "row", flexWrap: "wrap", alignItems: "center", columnGap: 8, rowGap: 2 },
  shrink: { flexShrink: 1 },
  right: { alignItems: "flex-end", gap: 2, maxWidth: "50%" },
});
