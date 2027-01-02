import { StyleSheet, View } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";

/** How far something is, 0 to 100. The words beside it say the same, so screen readers skip it. */
export function Progress({ percent }: { percent: number }) {
  const { colors } = useTheme();
  const width = Math.min(100, Math.max(0, percent || 0));
  return (
    <View accessible={false} style={[styles.track, { backgroundColor: colors.sunken }]}>
      <View testID="progress" style={[styles.done, { width: `${width}%`, backgroundColor: colors.accent }]} />
    </View>
  );
}

const styles = StyleSheet.create({
  track: { height: 6, borderRadius: radii.pill, overflow: "hidden" },
  done: { height: 6, borderRadius: radii.pill },
});
