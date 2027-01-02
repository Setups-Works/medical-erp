import { ActivityIndicator } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { Card } from "./Card";
import { Icon } from "./Icon";
import { ListRow } from "./ListRow";
import type { SelectOption } from "./Select";
import { Sheet } from "./Sheet";

type Props<T extends string> = {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  value: T | null;
  options: readonly (SelectOption & { value: T })[];
  /** Close it here, or once the choice is saved. */
  onChoose: (value: T) => void;
  /** The choice being saved. */
  saving?: string;
  /** Above the list: why it could not be saved. */
  children?: React.ReactNode;
};

/** Choose one from a short list, opened from a row that shows the present choice. In a form use `<Select>`. */
export function ChoiceSheet<T extends string>({ open, onClose, title, description, value, options, onChoose, saving, children }: Props<T>) {
  const { colors } = useTheme();
  return (
    <Sheet open={open} onClose={onClose} title={title} description={description}>
      {children}
      <Card list>
        {options.map((o) => (
          <ListRow
            key={o.value}
            title={o.label}
            sub={o.sub}
            selected={o.value === value}
            right={saving === o.value ? <ActivityIndicator size="small" color={colors.accent} /> : o.value === value ? <Icon name="check" color="accent" /> : <></>}
            onPress={() => {
              if (saving === undefined) onChoose(o.value);
            }}
          />
        ))}
      </Card>
    </Sheet>
  );
}
