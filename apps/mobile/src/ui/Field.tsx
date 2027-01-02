import { createContext, useContext, useState } from "react";
import { Pressable, StyleSheet, TextInput, View, type TextInputProps } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { fonts } from "@/theme/fonts";
import { radii } from "@/theme/tokens";
import { Button } from "./Button";
import { Icon } from "./Icon";
import { Text } from "./Text";
import { TOUCH } from "./touch";

type FieldInfo = { label?: string; hint?: string; error?: string };
const FieldContext = createContext<FieldInfo>({});
/** For a control of the kit that is not an `<Input>`. */
export const useField = () => useContext(FieldContext);

/** Label, control and hint or error. The control inside takes its spoken name from here. */
export function Field({ label, hint, error, required, optional, children }: { label: string; hint?: string; /** From Zod or the API. */ error?: string; required?: boolean; optional?: boolean; children: React.ReactNode }) {
  return (
    <FieldContext.Provider value={{ label: required ? `${label}, required` : label, hint, error }}>
      <View style={styles.field}>
        <Text variant="label" color="ink2" accessible={false}>
          {label}
          {required ? <Text variant="label" color="critical">{" *"}</Text> : null}
          {optional ? <Text variant="small" color="ink4">{" (optional)"}</Text> : null}
        </Text>
        {children}
        {error ? (
          <Text variant="small" color="critical" accessibilityRole="alert" accessibilityLiveRegion="polite">
            {error}
          </Text>
        ) : hint ? (
          <Text variant="small" color="ink3">
            {hint}
          </Text>
        ) : null}
      </View>
    </FieldContext.Provider>
  );
}

export type InputProps = Omit<TextInputProps, "style" | "placeholderTextColor"> & {
  ref?: React.Ref<React.ComponentRef<typeof TextInput>>;
  /** Inside the left edge, such as "+91". */
  prefix?: React.ReactNode;
  /** Inside the right edge, such as a clear button. */
  suffix?: React.ReactNode;
  /** A small button inside the right edge that works on what is typed, such as Fetch on a GSTIN. `label`: its full name for a screen reader. */
  action?: { title: string; label?: string; loading?: boolean; onPress: () => void };
};

export function Input({ prefix, suffix, action, secureTextEntry, editable = true, onFocus, onBlur, ...props }: InputProps) {
  const { colors, isDark } = useTheme();
  const field = useContext(FieldContext);
  const [focused, setFocused] = useState(false);
  const [shown, setShown] = useState(false);
  return (
    <View style={[styles.box, { backgroundColor: editable ? colors.raised : colors.sunken, borderColor: field.error ? colors.critical : focused ? colors.line3 : colors.line2 }]}>
      {typeof prefix === "string" ? <Text color="ink3">{prefix}</Text> : prefix}
      <TextInput
        accessibilityLabel={field.label}
        accessibilityHint={field.error ?? field.hint}
        keyboardAppearance={isDark ? "dark" : "light"}
        selectionColor={colors.accent}
        {...props}
        editable={editable}
        secureTextEntry={secureTextEntry && !shown}
        placeholderTextColor={colors.ink4}
        onFocus={(e) => {
          setFocused(true);
          onFocus?.(e);
        }}
        onBlur={(e) => {
          setFocused(false);
          onBlur?.(e);
        }}
        style={[styles.input, { color: editable ? colors.ink : colors.ink3 }]}
      />
      {suffix}
      {action ? (
        <View style={styles.action}>
          <Button size="sm" variant="outline" {...action} />
        </View>
      ) : null}
      {secureTextEntry ? (
        <Pressable accessibilityRole="button" accessibilityLabel={shown ? "Hide password" : "Show password"} onPress={() => setShown(!shown)} hitSlop={1} style={styles.inside}>
          <Icon name={shown ? "eye-off" : "eye"} color="ink3" />
        </Pressable>
      ) : null}
    </View>
  );
}

/** The search box of a list. The screen decides when to ask the server. */
export function SearchField({ value, onChangeText, label, ...props }: Omit<InputProps, "prefix" | "suffix" | "action" | "accessibilityLabel"> & { value: string; onChangeText: (value: string) => void; /** What is searched, such as "Search medicines". */ label: string }) {
  return (
    <Input
      autoCorrect={false}
      autoCapitalize="none"
      returnKeyType="search"
      {...props}
      accessibilityLabel={label}
      value={value}
      onChangeText={onChangeText}
      prefix={<Icon name="search" color="ink3" />}
      suffix={
        value ? (
          <Pressable accessibilityRole="button" accessibilityLabel="Clear search" onPress={() => onChangeText("")} hitSlop={1} style={styles.inside}>
            <Icon name="x" color="ink3" />
          </Pressable>
        ) : null
      }
    />
  );
}

const styles = StyleSheet.create({
  field: { gap: 6 },
  box: { flexDirection: "row", alignItems: "center", gap: 10, minHeight: TOUCH, borderWidth: 1, borderRadius: radii.ctl, paddingLeft: 12, overflow: "hidden" },
  input: { flex: 1, minHeight: TOUCH - 2, paddingVertical: 8, paddingRight: 12, fontFamily: fonts.regular, fontSize: 15 },
  action: { paddingRight: 4 },
  inside: { width: TOUCH, minHeight: TOUCH - 2, alignItems: "center", justifyContent: "center" },
});
