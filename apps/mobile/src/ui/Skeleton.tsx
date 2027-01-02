import { useEffect, useState } from "react";
import { AccessibilityInfo, Animated, type DimensionValue } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";

/** A grey block where something is loading. It stands still for people who asked for less motion. */
export function Skeleton({ width = "100%", height = 16 }: { width?: DimensionValue; height?: number }) {
  const { colors } = useTheme();
  const [opacity] = useState(() => new Animated.Value(1));
  useEffect(() => {
    const pulse = Animated.loop(
      Animated.sequence([
        Animated.timing(opacity, { toValue: 0.5, duration: 900, useNativeDriver: true }),
        Animated.timing(opacity, { toValue: 1, duration: 900, useNativeDriver: true }),
      ]),
    );
    let gone = false;
    void AccessibilityInfo.isReduceMotionEnabled().then((still) => {
      if (!still && !gone) pulse.start();
    });
    return () => {
      gone = true;
      pulse.stop();
    };
  }, [opacity]);
  return <Animated.View accessible={false} testID="skeleton" style={{ width, height, opacity, borderRadius: radii.ctl, backgroundColor: colors.sunken }} />;
}
