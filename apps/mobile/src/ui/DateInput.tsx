import { useState } from "react";
import { Input } from "./Field";

const pad = (n: number) => String(n).padStart(2, "0");

/** "31/03/2029" as yyyy-MM-dd. Empty while it is not a whole date, and for a day that does not exist. */
export function isoFromTyped(text: string): string {
  const [, d, m, y] = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(text) ?? [];
  if (!d || !m || !y) return "";
  const date = new Date(Date.UTC(Number(y), Number(m) - 1, Number(d)));
  return date.getUTCDate() === Number(d) && date.getUTCMonth() === Number(m) - 1 ? `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}` : "";
}
const typedFromIso = (iso: string) => iso.split("-").reverse().join("/");

/** The digits with the strokes put in: day, month, year. */
export const withStrokes = (text: string) => {
  const digits = text.replace(/\D/g, "").slice(0, 8);
  return [digits.slice(0, 2), digits.slice(2, 4), digits.slice(4)].filter(Boolean).join("/");
};

/**
 * A date, typed as on the paper: day, month, year. Inside a `<Field>`. `value` is the API's yyyy-MM-dd; what is not a real date gives an
 * unfinished text, which the form's rule refuses.
 */
export function DateInput({ value, onChange, onBlur }: { value: string; onChange: (iso: string) => void; onBlur?: () => void }) {
  const [text, setText] = useState(typedFromIso(value));
  // The value was changed from outside, such as by another field.
  const shown = /^\d{4}-/.test(value) && isoFromTyped(text) !== value ? typedFromIso(value) : text;
  return (
    <Input
      value={shown}
      placeholder="DD/MM/YYYY"
      keyboardType="number-pad"
      maxLength={10}
      onBlur={onBlur}
      onChangeText={(next) => {
        const typed = withStrokes(next);
        setText(typed);
        onChange(isoFromTyped(typed) || typed);
      }}
    />
  );
}
