import { useState } from "react";
import { View } from "react-native";
import { Card } from "./Card";
import { Input, type InputProps } from "./Field";
import { ListRow } from "./ListRow";

const SHOWN = 5;

/** Type freely, or tap one of the suggestions below. Inside a `<Field>`. */
export function SuggestInput({ value, onChange, suggestions, describe, ...props }: Omit<InputProps, "value" | "onChangeText" | "onChange"> & { value: string; onChange: (value: string) => void; suggestions: readonly string[]; /** More about a suggestion, shown below it and searched too. */ describe?: (suggestion: string) => string | undefined }) {
  const [active, setActive] = useState(false);
  const typed = value.trim().toLowerCase();
  const found = active && !suggestions.some((s) => s.toLowerCase() === typed) ? suggestions.filter((s) => `${s} ${describe?.(s) ?? ""}`.toLowerCase().includes(typed)).slice(0, SHOWN) : [];
  return (
    <View>
      <Input
        {...props}
        value={value}
        onFocus={(e) => {
          setActive(true);
          props.onFocus?.(e);
        }}
        onChangeText={(next) => {
          setActive(true);
          onChange(next);
        }}
      />
      {found.length ? (
        <Card list>
          {found.map((s) => (
            <ListRow
              key={s}
              title={s}
              sub={describe?.(s)}
              right={<></>}
              onPress={() => {
                setActive(false);
                onChange(s);
              }}
            />
          ))}
        </Card>
      ) : null}
    </View>
  );
}
