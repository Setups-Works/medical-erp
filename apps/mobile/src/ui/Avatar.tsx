import { StyleSheet, View } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { Text } from "./Text";

/** The first letter of a person's name in a circle. Decoration: the name stands beside it. */
export function Avatar({ name }: { name: string }) {
  const { colors } = useTheme();
  return (
    <View accessible={false} accessibilityElementsHidden importantForAccessibility="no-hide-descendants" style={[styles.circle, { backgroundColor: colors.accentWash }]}>
      <Text variant="heading" color="accent" maxFontSizeMultiplier={1.2}>
        {[...name.trim()][0]?.toUpperCase() ?? ""}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({ circle: { width: 46, height: 46, borderRadius: 23, alignItems: "center", justifyContent: "center" } });
