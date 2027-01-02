import { useState } from "react";
import { Pressable, StyleSheet, TextInput, View } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { fonts } from "@/theme/fonts";
import { radii } from "@/theme/tokens";
import { Icon } from "./Icon";
import { TOUCH } from "./touch";

/** The whole number nearest to what was typed that is allowed, or the old one when nothing was typed. */
export const settleQty = (typed: string, before: number, min: number, max: number) =>
  typed === "" ? before : Math.min(max, Math.max(min, Number.parseInt(typed, 10)));

/** A whole quantity (packs, strips): step with − and +, or tap the number and type it. */
export function Qty({ value, onChange, label, min = 0, max = 99_999 }: { value: number; onChange: (value: number) => void; /** Of what, such as "Paracetamol 650 mg". */ label: string; min?: number; /** Such as the stock of the batch. */ max?: number }) {
  const { colors, isDark } = useTheme();
  const [draft, setDraft] = useState<string | null>(null);
  const set = (next: number) => {
    setDraft(null);
    if (next !== value) onChange(next);
  };
  // A step taken while typing starts from what is typed.
  const now = draft === null ? value : settleQty(draft, value, min, max);
  const step = (by: number, name: string) => {
    const stop = by < 0 ? now <= min : now >= max;
    return (
      <Pressable accessibilityRole="button" accessibilityLabel={`${name} ${label}`} accessibilityState={{ disabled: stop }} disabled={stop} onPress={() => set(now + by)} style={({ pressed }) => [styles.step, pressed && { backgroundColor: colors.press }]}>
        <Icon name={by < 0 ? "minus" : "plus"} size={16} color={stop ? "ink4" : "ink2"} />
      </Pressable>
    );
  };
  return (
    <View style={[styles.box, { borderColor: colors.line2, backgroundColor: colors.raised }]}>
      {step(-1, "One less of")}
      <TextInput
        accessibilityLabel={`Quantity of ${label}`}
        keyboardType="number-pad"
        keyboardAppearance={isDark ? "dark" : "light"}
        selectTextOnFocus
        selectionColor={colors.accent}
        value={draft ?? String(value)}
        onChangeText={(t) => setDraft(t.replace(/\D/g, ""))}
        onBlur={() => set(now)}
        style={[styles.number, { color: colors.ink }]}
      />
      {step(1, "One more of")}
    </View>
  );
}

const styles = StyleSheet.create({
  box: { flexDirection: "row", alignItems: "center", alignSelf: "flex-start", borderWidth: 1, borderRadius: radii.ctl, overflow: "hidden" },
  step: { width: TOUCH, minHeight: TOUCH, alignItems: "center", justifyContent: "center", alignSelf: "stretch" },
  number: { minWidth: 32, minHeight: TOUCH, padding: 0, textAlign: "center", fontFamily: fonts.mono, fontSize: 14, fontVariant: ["tabular-nums"] },
});
