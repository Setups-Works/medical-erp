import { useState } from "react";
import { Keyboard, Pressable, StyleSheet } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Card } from "./Card";
import { Empty } from "./Empty";
import { SearchField, useField } from "./Field";
import { Icon } from "./Icon";
import { ListRow } from "./ListRow";
import { Sheet } from "./Sheet";
import { Text } from "./Text";
import { TOUCH } from "./touch";

export type SelectOption = { value: string; label: string; sub?: string };
/** A list longer than this gets a search box. */
const SEARCH_FROM = 9;

/** Choose one from a list, inside a `<Field>`. For two to four short choices use `<Segmented>`. */
export function Select({ value, onValueChange, options, placeholder }: { value: string; onValueChange: (value: string) => void; options: readonly SelectOption[]; placeholder: string }) {
  const { colors } = useTheme();
  const field = useField();
  const [open, setOpen] = useState(false);
  const [search, setSearch] = useState("");
  const chosen = options.find((o) => o.value === value);
  const found = options.filter((o) => o.label.toLowerCase().includes(search.trim().toLowerCase()));
  const close = () => {
    setOpen(false);
    setSearch("");
  };
  return (
    <>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`${field.label ?? placeholder}: ${chosen?.label ?? "nothing chosen"}`}
        accessibilityHint={field.error ?? field.hint}
        onPress={() => {
          Keyboard.dismiss();
          setOpen(true);
        }}
        style={({ pressed }) => [styles.box, { backgroundColor: pressed ? colors.press : colors.raised, borderColor: field.error ? colors.critical : colors.line2 }]}
      >
        <Text color={chosen ? "ink" : "ink4"} style={styles.words}>
          {chosen?.label ?? placeholder}
        </Text>
        <Icon name="chevron-down" color="ink3" />
      </Pressable>
      <Sheet open={open} onClose={close} title={placeholder}>
        {options.length >= SEARCH_FROM ? <SearchField label="Search the list" placeholder="Search" value={search} onChangeText={setSearch} /> : null}
        {found.length ? (
          <Card list>
            {found.map((o) => (
              <ListRow
                key={o.value}
                title={o.label}
                sub={o.sub}
                selected={o.value === value}
                right={o.value === value ? <Icon name="check" color="accent" /> : <></>}
                onPress={() => {
                  onValueChange(o.value);
                  close();
                }}
              />
            ))}
          </Card>
        ) : (
          <Empty title="Nothing found. Check the spelling." />
        )}
      </Sheet>
    </>
  );
}

const styles = StyleSheet.create({
  box: { flexDirection: "row", alignItems: "center", gap: 10, minHeight: TOUCH, borderWidth: 1, borderRadius: radii.ctl, paddingHorizontal: 12, paddingVertical: 8 },
  words: { flex: 1 },
});
