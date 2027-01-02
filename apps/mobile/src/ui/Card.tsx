import { Children, Fragment } from "react";
import { StyleSheet, View, type ViewProps } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";

/** Flat card: raised surface, hairline border, no shadow. `list` removes the padding and puts a hairline between the rows. */
export function Card({ list, style, children, ...props }: ViewProps & { list?: boolean }) {
  const { colors } = useTheme();
  return (
    <View {...props} style={[styles.card, { backgroundColor: colors.raised, borderColor: colors.line }, list ? styles.list : styles.padded, style]}>
      {list
        ? Children.toArray(children).map((row, i) => (
            <Fragment key={i}>
              {i > 0 && <View style={[styles.rule, { backgroundColor: colors.line }]} />}
              {row}
            </Fragment>
          ))
        : children}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderRadius: radii.card, borderWidth: 1 },
  padded: { padding: 16 },
  list: { overflow: "hidden" },
  rule: { height: 1 },
});
