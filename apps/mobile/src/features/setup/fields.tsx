import type { Option } from "@marunthagam/api-client";
import { type Control, Controller, type FieldPath, type FieldValues } from "react-hook-form";
import { DateInput, Field, Input, type InputProps, Segmented, Select, type SelectOption, SuggestInput } from "@/ui";

type Base<T extends FieldValues> = { control: Control<T, unknown, never> | Control<T>; name: FieldPath<T>; label: string; hint?: string; optional?: boolean };
const controlOf = <T extends FieldValues>(c: Base<T>["control"]) => c as Control<T>;

export const toOptions = (list: readonly Option[] | undefined): SelectOption[] => (list ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? o.code ?? "" }));

/** Words and numbers. `upper` for what is always in capitals: GSTIN, PAN, a branch code. */
export function TextField<T extends FieldValues>({ control, name, label, hint, optional, upper, suggestions, describe, ...input }: Base<T> & Omit<InputProps, "value" | "onChangeText"> & { upper?: boolean; suggestions?: readonly string[]; describe?: (suggestion: string) => string | undefined }) {
  return (
    <Controller
      control={controlOf(control)}
      name={name}
      render={({ field, fieldState }) => {
        const change = (v: string) => field.onChange(upper ? v.toUpperCase() : v);
        const all = { ...(upper ? { autoCapitalize: "characters" as const, autoCorrect: false } : {}), ...input, onBlur: field.onBlur };
        return (
          <Field label={label} hint={hint} optional={optional} error={fieldState.error?.message}>
            {suggestions ? <SuggestInput {...all} value={field.value ?? ""} onChange={change} suggestions={suggestions} describe={describe} /> : <Input {...all} value={field.value ?? ""} onChangeText={change} />}
          </Field>
        );
      }}
    />
  );
}

/** One from a list the server gave: side by side when there are two or three, else a sheet. */
export function ChoiceField<T extends FieldValues>({ control, name, label, hint, optional, options, placeholder }: Base<T> & { options: readonly SelectOption[]; placeholder: string }) {
  return (
    <Controller
      control={controlOf(control)}
      name={name}
      render={({ field, fieldState }) => (
        <Field label={label} hint={hint} optional={optional} error={fieldState.error?.message}>
          {options.length > 1 && options.length <= 3 ? <Segmented label={label} value={field.value ?? ""} onValueChange={field.onChange} options={options} /> : <Select value={field.value ?? ""} onValueChange={field.onChange} options={options} placeholder={placeholder} />}
        </Field>
      )}
    />
  );
}

export function DateField<T extends FieldValues>({ control, name, label, hint }: Base<T>) {
  return <Controller control={controlOf(control)} name={name} render={({ field, fieldState }) => <Field label={label} hint={hint} error={fieldState.error?.message}><DateInput value={field.value ?? ""} onChange={field.onChange} onBlur={field.onBlur} /></Field>} />;
}
