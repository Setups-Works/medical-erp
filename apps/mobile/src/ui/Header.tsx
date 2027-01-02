import { Pressable, StyleSheet, View } from "react-native";
import { Button } from "./Button";
import { Icon } from "./Icon";
import { Text } from "./Text";

/** The top of a screen. With `onBack` it is a screen below another one, with a smaller title. */
export function Header({ title, sub, subAction, onBack, right }: { title: string; sub?: string; /** Makes the line under the title a button, such as the branch it names. */ subAction?: { label: string; onPress: () => void }; onBack?: () => void; right?: React.ReactNode }) {
  return (
    <View style={styles.header}>
      {onBack ? (
        <View style={styles.back}>
          <Button variant="ghost" icon="arrow-left" label="Back" onPress={onBack} />
        </View>
      ) : null}
      <View style={styles.words}>
        <Text variant={onBack ? "heading" : "title"} accessibilityRole="header">
          {title}
        </Text>
        {sub && subAction ? (
          <Pressable accessibilityRole="button" accessibilityLabel={`${sub}. ${subAction.label}`} onPress={subAction.onPress} hitSlop={{ top: 4, bottom: 12 }} style={styles.sub}>
            <Text variant="small" color="ink3" style={styles.subText}>
              {sub}
            </Text>
            <Icon name="chevron-down" color="ink3" size={14} />
          </Pressable>
        ) : sub ? (
          <Text variant="small" color="ink3">
            {sub}
          </Text>
        ) : null}
      </View>
      {right ? <View>{right}</View> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  header: { flexDirection: "row", alignItems: "center", gap: 8, paddingHorizontal: 16, paddingTop: 8, paddingBottom: 12 },
  back: { marginLeft: -12 },
  words: { flex: 1 },
  sub: { flexDirection: "row", alignItems: "center", gap: 4, minHeight: 28, alignSelf: "flex-start" },
  subText: { flexShrink: 1 },
});
