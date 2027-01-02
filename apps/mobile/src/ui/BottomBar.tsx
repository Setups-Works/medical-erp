import { translate } from "@marunthagam/ui/i18n";
import { Pressable, StyleSheet, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useTheme } from "@/theme/ThemeProvider";
import { Icon, type IconName } from "./Icon";
import { Text } from "./Text";
import { TOUCH } from "./touch";

export type BarItem = { key: string; label: string; icon: IconName; /** Something waits there: shows a dot. */ attention?: boolean };

/** The bar at the bottom. Which items it gets is decided by the menu (src/access/menu.ts), never here. */
export function BottomBar({ items, active, onSelect }: { items: readonly BarItem[]; active: string; onSelect: (key: string) => void }) {
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  return (
    <View accessibilityRole="tablist" style={[styles.bar, { backgroundColor: colors.raised, borderColor: colors.line, paddingBottom: Math.max(8, insets.bottom) }]}>
      {items.map((item) => {
        const on = item.key === active;
        const color = on ? "accent" : "ink3";
        return (
          <Pressable key={item.key} accessibilityRole="tab" accessibilityState={{ selected: on }} accessibilityLabel={item.attention ? `${translate(item.label)}, ${translate("Needs attention").toLowerCase()}` : item.label} onPress={() => onSelect(item.key)} style={styles.item}>
            <View>
              <Icon name={item.icon} size={20} color={color} />
              {item.attention ? <View style={[styles.dot, { backgroundColor: colors.coral, borderColor: colors.raised }]} /> : null}
            </View>
            {/* Five words share one line, so here alone the text stops growing; both phones do the same with their own bars. */}
            <Text variant={on ? "label" : "small"} color={color} maxFontSizeMultiplier={1.2} style={styles.label}>
              {item.label}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  bar: { flexDirection: "row", borderTopWidth: 1, paddingHorizontal: 4, paddingTop: 6 },
  item: { flex: 1, minHeight: TOUCH, alignItems: "center", justifyContent: "center", gap: 3 },
  label: { fontSize: 11, lineHeight: 15, textAlign: "center" },
  dot: { position: "absolute", top: -3, right: -4, width: 9, height: 9, borderRadius: 5, borderWidth: 1 },
});
